package zhb.company.smart_home.ui.wall

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import zhb.company.smart_home.domain.wall.HourForecast
import zhb.company.smart_home.domain.wall.MoonPhase
import zhb.company.smart_home.domain.wall.PumpRun
import zhb.company.smart_home.domain.wall.WeatherKind

/** The wall's own palette (from the approved prototype): calm panels, color only where it means something. */
@Immutable
data class WallColors(
    val bg: Color,
    val panel: Color,
    val line: Color,
    val fg: Color,
    val muted: Color,
    /** Sun, solar. */
    val accent: Color,
    /** Cold, water, rain. */
    val cool: Color,
    /** Heating. */
    val warm: Color,
    val ok: Color,
    /** Bad: poor air, not a day for a run. */
    val bad: Color,
) {
    companion object {
        val Dark = WallColors(
            bg = Color(0xFF0F1418), panel = Color(0xFF171E23), line = Color(0xFF26313A), fg = Color(0xFFE8EEF2),
            muted = Color(0xFF8B9AA6), accent = Color(0xFFF2B84B), cool = Color(0xFF6FB7E0), warm = Color(0xFFEF8A5C), ok = Color(0xFF69C08B),
            bad = Color(0xFFE5534B),
        )
        val Light = WallColors(
            bg = Color(0xFFEEF2F4), panel = Color(0xFFFFFFFF), line = Color(0xFFD8E0E5), fg = Color(0xFF172026),
            muted = Color(0xFF5D6B76), accent = Color(0xFFC98A12), cool = Color(0xFF2B7FB0), warm = Color(0xFFC8582A), ok = Color(0xFF2F8F57),
            bad = Color(0xFFC93A33),
        )
    }
}

val LocalWallColors = staticCompositionLocalOf { WallColors.Dark }

/** Roboto Condensed, light and regular: the big numbers (system fonts, nothing to download). */
val CondensedLight = FontFamily(Typeface.create("sans-serif-condensed-light", Typeface.NORMAL))
val Condensed = FontFamily(
    // Regular and bold of the system's condensed Roboto, so FontWeight.SemiBold/Bold stay bold.
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Normal),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.SemiBold),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold),
)

/** Simple weather icons drawn in the wall's colors. */
@Composable
fun WeatherIcon(kind: WeatherKind, modifier: Modifier) {
    val c = LocalWallColors.current
    Canvas(modifier) { drawWeather(kind, c) }
}

private fun DrawScope.drawWeather(kind: WeatherKind, c: WallColors) {
    val s = size.minDimension
    val u = s / 48f
    fun cloud(dy: Float, color: Color) {
        val p = Path().apply {
            moveTo(13 * u, (36 + dy) * u)
            lineTo(35 * u, (36 + dy) * u)
            cubicTo(46 * u, (36 + dy) * u, 46 * u, (20 + dy) * u, 35 * u, (20 + dy) * u)
            cubicTo(32 * u, (10 + dy) * u, 16 * u, (10 + dy) * u, 14 * u, (23 + dy) * u)
            cubicTo(5 * u, (23 + dy) * u, 5 * u, (36 + dy) * u, 13 * u, (36 + dy) * u)
            close()
        }
        drawPath(p, color)
    }
    fun drops(color: Color, flakes: Boolean = false) {
        listOf(17f, 25f, 33f).forEach { x ->
            if (flakes) drawCircle(color, 2.2f * u, Offset(x * u, 39 * u))
            else drawLine(color, Offset(x * u, 35 * u), Offset((x - 2) * u, 41 * u), 3 * u, StrokeCap.Round)
        }
    }
    when (kind) {
        WeatherKind.CLEAR -> {
            drawCircle(c.accent, 9 * u, Offset(24 * u, 24 * u))
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val dx = kotlin.math.cos(a).toFloat()
                val dy = kotlin.math.sin(a).toFloat()
                drawLine(c.accent, Offset((24 + dx * 14) * u, (24 + dy * 14) * u), Offset((24 + dx * 19) * u, (24 + dy * 19) * u), 3 * u, StrokeCap.Round)
            }
        }
        WeatherKind.PARTLY -> {
            drawCircle(c.accent, 8 * u, Offset(18 * u, 18 * u))
            cloud(2f, c.muted)
        }
        WeatherKind.CLOUDY -> cloud(0f, c.muted)
        WeatherKind.FOG -> listOf(18f to 9f, 25f to 6f, 32f to 11f).forEach { (y, x) ->
            drawLine(c.muted, Offset(x * u, y * u), Offset((48 - x) * u, y * u), 3.5f * u, StrokeCap.Round)
        }
        WeatherKind.DRIZZLE, WeatherKind.RAIN, WeatherKind.SHOWERS -> {
            if (kind == WeatherKind.SHOWERS) drawCircle(c.accent, 7 * u, Offset(16 * u, 12 * u))
            cloud(-6f, c.muted)
            drops(c.cool)
        }
        WeatherKind.SNOW -> {
            cloud(-6f, c.muted)
            drops(c.fg, flakes = true)
        }
        WeatherKind.THUNDER -> {
            cloud(-6f, c.muted)
            val bolt = Path().apply {
                moveTo(25 * u, 31 * u); lineTo(19 * u, 40 * u); lineTo(24 * u, 40 * u); lineTo(21 * u, 47 * u); lineTo(30 * u, 36 * u); lineTo(25 * u, 36 * u); close()
            }
            drawPath(bolt, c.accent)
        }
    }
}

/**
 * The next hours: temperature line with labels, rain bars (mm) under it, hours on the axis,
 * the first one labelled [nowLabel]. Drawn once per forecast (all work in the draw cache).
 */
@Composable
fun HourlyChart(hours: List<HourForecast>, nowLabel: String, modifier: Modifier) {
    val c = LocalWallColors.current
    val measurer = rememberTextMeasurer()
    val valueStyle = remember(c) { TextStyle(color = c.fg, fontSize = 13.sp, fontFamily = Condensed) }
    val axisStyle = remember(c) { TextStyle(color = c.muted, fontSize = 11.sp, fontFamily = Condensed) }
    Spacer(
        modifier.drawWithCache {
            val n = hours.size
            val padX = 18.dp2px(density)
            val axisH = 16.dp2px(density)
            val top = 20.dp2px(density)
            val bottom = size.height - axisH - 22.dp2px(density)
            val lo = (hours.minOfOrNull { it.temperature } ?: 0.0) - 1
            val hi = (hours.maxOfOrNull { it.temperature } ?: 1.0) + 1
            fun x(i: Int) = if (n <= 1) size.width / 2 else padX + i * (size.width - 2 * padX) / (n - 1)
            fun y(t: Double) = (bottom - (t - lo) / (hi - lo) * (bottom - top)).toFloat()
            val line = Path().apply { hours.forEachIndexed { i, h -> if (i == 0) moveTo(x(i), y(h.temperature)) else lineTo(x(i), y(h.temperature)) } }
            val fill = Path().apply {
                addPath(line)
                lineTo(x(n - 1), bottom)
                lineTo(x(0), bottom)
                close()
            }
            val values = hours.map { measurer.measure("${it.temperature.roundToInt()}°", valueStyle) }
            val labels = hours.mapIndexed { i, h ->
                val text = if (i == 0) nowLabel else java.time.Instant.ofEpochMilli(h.atMs).atZone(java.time.ZoneId.systemDefault()).hour.toString()
                measurer.measure(text, axisStyle)
            }
            val barW = 12.dp2px(density)
            val rainMax = 22.dp2px(density)
            onDrawBehind {
                hours.forEachIndexed { i, h ->
                    if (h.precipitationMm >= 0.1) {
                        val bh = (h.precipitationMm * 10 * density).toFloat().coerceIn(3f, rainMax)
                        drawRoundRect(c.cool.copy(alpha = 0.5f), Offset(x(i) - barW / 2, size.height - axisH - 2 - bh), Size(barW, bh), CornerRadius(3f, 3f))
                    }
                }
                drawPath(fill, c.accent.copy(alpha = 0.10f))
                drawPath(line, c.accent, style = Stroke(2.5f * density, join = StrokeJoin.Round))
                hours.forEachIndexed { i, h ->
                    drawCircle(c.accent, (if (i == 0) 4f else 2.5f) * density, Offset(x(i), y(h.temperature)))
                    val v = values[i]
                    drawText(v, topLeft = Offset(x(i) - v.size.width / 2, y(h.temperature) - v.size.height - 4))
                    val l = labels[i]
                    drawText(l, topLeft = Offset(x(i) - l.size.width / 2, size.height - l.size.height))
                }
            }
        },
    )
}

/** Today's heat pump runs on a 0-24 h strip; the part after now is faded, now is a thin mark. */
@Composable
fun RunStrip(runs: List<PumpRun>, dayStartMs: Long, nowMs: Long, modifier: Modifier) {
    val c = LocalWallColors.current
    Spacer(
        modifier.drawWithCache {
            val dayMs = 24 * 3_600_000f
            fun x(ms: Long) = ((ms - dayStartMs) / dayMs).coerceIn(0f, 1f) * size.width
            val radius = CornerRadius(5 * density, 5 * density)
            onDrawBehind {
                drawRoundRect(c.line, cornerRadius = radius)
                runs.forEach { r ->
                    val x0 = x(r.startMs)
                    val w = (x(r.endMs) - x0).coerceAtLeast(1.5f * density)
                    drawRect(c.warm, Offset(x0, 0f), Size(w, size.height))
                }
                val nowX = x(nowMs)
                drawRect(c.panel.copy(alpha = 0.55f), Offset(nowX, 0f), Size(size.width - nowX, size.height))
                drawRect(c.fg, Offset(nowX - density, -2 * density), Size(2 * density, size.height + 4 * density))
            }
        },
    )
}

private fun Int.dp2px(density: Float) = this * density

/** An arrow showing where the wind blows to; [fromDegrees] is where it comes from (0 = north). */
@Composable
fun WindArrow(fromDegrees: Double, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension
        rotate(((fromDegrees + 180) % 360).toFloat()) {
            val cx = size.width / 2
            val top = (size.height - w) / 2 + w * 0.08f
            val bottom = top + w * 0.84f
            drawLine(color, Offset(cx, bottom), Offset(cx, top + w * 0.2f), w * 0.11f, StrokeCap.Round)
            val head = Path().apply {
                moveTo(cx, top)
                lineTo(cx + w * 0.26f, top + w * 0.34f)
                lineTo(cx - w * 0.26f, top + w * 0.34f)
                close()
            }
            drawPath(head, color)
        }
    }
}

/** The Moon as it looks now: the lit part on the right while waxing, on the left while waning. */
@Composable
fun MoonIcon(phase: MoonPhase, modifier: Modifier) {
    val c = LocalWallColors.current
    Canvas(modifier) {
        drawMoon(phase, Offset(size.width / 2, size.height / 2), size.minDimension / 2, lit = c.fg, dark = c.line)
    }
}

/** Draws the Moon's disc with its lit part ([MoonIcon], and the Moon on the night arc). */
fun DrawScope.drawMoon(phase: MoonPhase, center: Offset, r: Float, lit: Color, dark: Color) {
    drawCircle(dark, r, center)
    // Half disc on the lit side, then the terminator as an ellipse: dark for a crescent, lit for a gibbous moon.
    drawArc(lit, startAngle = if (phase.waxing) -90f else 90f, sweepAngle = 180f, useCenter = true, topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r))
    val rx = r * kotlin.math.abs(kotlin.math.cos(2 * Math.PI * phase.fraction)).toFloat()
    drawOval(if (phase.illumination < 0.5) dark else lit, topLeft = Offset(center.x - rx, center.y - r), size = Size(2 * rx, 2 * r))
}

/** One body's path for [SkyArc]: rise and set (ms). */
data class SkyPath(val riseMs: Long?, val setMs: Long?) {
    fun isUp(nowMs: Long) = riseMs != null && setMs != null && setMs > riseMs && nowMs in riseMs..setMs
    fun progress(nowMs: Long): Float =
        if (isUp(nowMs)) ((nowMs - riseMs!!).toFloat() / (setMs!! - riseMs)).coerceIn(0f, 1f) else 0f
}

/** What the sky picture shows at one minute. */
data class SkyScene(
    val nowMs: Long,
    val night: Boolean,
    /** The main path: the sun by day, the Moon at night. */
    val main: SkyPath,
    val moon: MoonPhase,
    /** By day, the Moon's own path when it is up, drawn faintly. */
    val dayMoon: SkyPath?,
    /** 1 at sunrise or sunset, fading to 0 within 45 minutes: the sky turns warm near the horizon. */
    val twilight: Float,
    /** Yard lights on (Node 2): the lamp next to the house glows. */
    val yardLights: Boolean,
    /** The heat pump runs: smoke from the chimney. */
    val heating: Boolean,
    /** The fountain pump runs (Node 1): a fountain splashes next to the house. */
    val fountain: Boolean,
    /** The wall radio plays: a note next to the house. */
    val radio: Boolean = false,
    /** The pool pump runs (Node 6): waves in the pool. */
    val poolPump: Boolean = false,
    /** The sprinklers water (Node 1): drops over the grass. */
    val sprinklers: Boolean = false,
)

/**
 * The sky over the house: a tinted sky (light by day, warm near the horizon at twilight, dark with a
 * few stars at night), the horizon with the house in the middle, and a half circle from the rise
 * (left) to the set (right) of the sun by day or the Moon at night. The part already travelled is
 * coloured and the body sits where it is now; by day a Moon that is up shows faintly on the same arc.
 * The house shows what the house is doing: a lit window at night, smoke while the heat pump runs, a
 * glowing lamp when the yard lights are on, a fountain while the fountain runs, a note while the
 * radio plays, waves in the pool while its pump runs and drops while the sprinklers water.
 */
@Composable
fun SkyArc(scene: SkyScene, modifier: Modifier) {
    val c = LocalWallColors.current
    Spacer(
        modifier.drawWithCache {
            val padX = 10 * density
            val horizonY = size.height - 4 * density
            val left = padX
            val right = size.width - padX
            val top = 8 * density
            val arc = androidx.compose.ui.geometry.Rect(left, top, right, horizonY + (horizonY - top))
            fun point(t: Float): Offset {
                val rad = Math.toRadians((180f + 180f * t).toDouble())
                return Offset(
                    (arc.center.x + arc.width / 2 * kotlin.math.cos(rad)).toFloat(),
                    (arc.center.y + arc.height / 2 * kotlin.math.sin(rad)).toFloat(),
                )
            }
            val t = scene.main.progress(scene.nowMs)
            val up = scene.main.isUp(scene.nowMs)
            val body = point(t)
            val moonDay = scene.dayMoon?.takeIf { it.isUp(scene.nowMs) }?.let { point(it.progress(scene.nowMs)) }
            val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4 * density, 5 * density))
            val trail = if (scene.night) c.cool else c.accent
            val sky = androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(
                    if (scene.night) Color(0xFF0A1022).copy(alpha = 0.55f) else c.cool.copy(alpha = 0.10f),
                    c.warm.copy(alpha = 0.22f * scene.twilight),
                ),
                endY = horizonY,
            )
            val stars = if (scene.night) {
                val rnd = java.util.Random(7)
                List(14) { Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * horizonY * 0.75f) to (0.6f + rnd.nextFloat()) }
            } else emptyList()

            // The house, standing on the horizon in the middle: walls, roof, chimney, door, window.
            val u = density
            val cx = size.width / 2
            val hw = 34 * u
            val hh = 22 * u
            val wallTop = horizonY - hh
            val roofTop = wallTop - 18 * u
            val roof = Path().apply {
                moveTo(cx - hw * 0.62f, wallTop)
                lineTo(cx, roofTop)
                lineTo(cx + hw * 0.62f, wallTop)
                close()
            }
            val chimney = androidx.compose.ui.geometry.Rect(cx + hw * 0.18f, roofTop + 5 * u, cx + hw * 0.32f, wallTop - 4 * u)
            val window = androidx.compose.ui.geometry.Rect(cx + 3 * u, wallTop + 6 * u, cx + 12 * u, wallTop + 14 * u)
            val door = androidx.compose.ui.geometry.Rect(cx - 12 * u, wallTop + 8 * u, cx - 4 * u, horizonY)
            // The yard lamp to the right, the fountain to the left.
            val lampX = cx + hw * 0.5f + 16 * u
            val lampTop = horizonY - 24 * u
            val fx = cx - hw * 0.5f - 22 * u
            val basin = androidx.compose.ui.geometry.Rect(fx - 12 * u, horizonY - 7 * u, fx + 12 * u, horizonY + 7 * u)
            // Pool to the far right (always there, waves while the pump runs); sprinkler to the far left.
            val pool = androidx.compose.ui.geometry.Rect(lampX + 12 * u, horizonY - 5 * u, lampX + 40 * u, horizonY)
            val sx = fx - 30 * u
            val spray = Path().apply {
                moveTo(sx - 13 * u, horizonY - 2 * u)
                quadraticTo(sx, horizonY - 20 * u, sx + 13 * u, horizonY - 2 * u)
            }
            // A note between the roof and the fountain while the radio plays.
            val noteX = cx - hw * 0.62f - 6 * u
            val noteY = roofTop + 10 * u
            val jet = Path().apply {
                moveTo(fx, horizonY - 5 * u)
                lineTo(fx, horizonY - 20 * u)
                moveTo(fx, horizonY - 20 * u)
                quadraticTo(fx - 9 * u, horizonY - 24 * u, fx - 11 * u, horizonY - 7 * u)
                moveTo(fx, horizonY - 20 * u)
                quadraticTo(fx + 9 * u, horizonY - 24 * u, fx + 11 * u, horizonY - 7 * u)
            }

            onDrawBehind {
                drawRect(sky, size = Size(size.width, horizonY))
                stars.forEach { (p, r) -> drawCircle(c.fg.copy(alpha = 0.55f), r * u, p) }
                drawLine(c.line, Offset(0f, horizonY), Offset(size.width, horizonY), 1.5f * u)
                drawArc(c.muted.copy(alpha = 0.6f), 180f, 180f, false, arc.topLeft, arc.size, style = Stroke(1.5f * u, pathEffect = dash))
                moonDay?.let { drawMoon(scene.moon, it, 6 * u, lit = c.fg.copy(alpha = 0.45f), dark = c.line.copy(alpha = 0.45f)) }
                if (up) {
                    drawArc(trail, 180f, 180f * t, false, arc.topLeft, arc.size, style = Stroke(2.5f * u, cap = StrokeCap.Round))
                    if (!scene.night) {
                        drawCircle(c.accent.copy(alpha = 0.18f), 16 * u, body)
                        drawCircle(c.accent.copy(alpha = 0.30f), 11 * u, body)
                        drawCircle(c.accent, 7 * u, body)
                    } else {
                        drawCircle(c.fg.copy(alpha = 0.10f), 14 * u, body)
                        drawMoon(scene.moon, body, 8 * u, lit = c.fg, dark = c.line)
                    }
                }

                // Smoke while heating: puffs rising and drifting right of the chimney.
                if (scene.heating) {
                    listOf(Triple(0f, 3f, 0.6f), Triple(5f, 4.2f, 0.45f), Triple(11f, 5.4f, 0.3f)).forEachIndexed { i, (dx, r, a) ->
                        drawCircle(c.muted.copy(alpha = a), r * u, Offset(chimney.center.x + dx * u, chimney.top - (5 + i * 8) * u))
                    }
                }
                drawRect(c.muted, chimney.topLeft, chimney.size)
                drawRect(c.muted, Offset(cx - hw / 2, wallTop), Size(hw, hh))
                drawPath(roof, c.muted)
                drawRect(c.panel, door.topLeft, door.size)
                if (scene.night) drawRect(c.accent.copy(alpha = 0.25f), window.inflate(3 * u).topLeft, window.inflate(3 * u).size)
                drawRect(if (scene.night) c.accent else c.panel, window.topLeft, window.size)

                // Yard lamp: a post with a head; it glows when the lights are on.
                drawLine(c.muted, Offset(lampX, horizonY), Offset(lampX, lampTop), 2f * u)
                if (scene.yardLights) {
                    drawCircle(c.accent.copy(alpha = 0.18f), 14 * u, Offset(lampX, lampTop))
                    drawCircle(c.accent.copy(alpha = 0.35f), 8 * u, Offset(lampX, lampTop))
                    drawCircle(c.accent, 3.5f * u, Offset(lampX, lampTop))
                } else {
                    drawCircle(c.muted, 3f * u, Offset(lampX, lampTop))
                }

                // Fountain: shown only while it runs, a basin with a jet and two falling arcs.
                if (scene.fountain) {
                    drawArc(c.muted, 0f, 180f, true, basin.topLeft, basin.size)
                    drawPath(jet, c.cool, style = Stroke(2f * u, cap = StrokeCap.Round))
                    drawCircle(c.cool, 1.6f * u, Offset(fx - 6 * u, horizonY - 26 * u))
                    drawCircle(c.cool, 1.6f * u, Offset(fx + 6 * u, horizonY - 25 * u))
                }

                // Pool: a basin in the ground; two little waves while the pump runs.
                drawRoundRect(c.cool.copy(alpha = 0.35f), pool.topLeft, pool.size, androidx.compose.ui.geometry.CornerRadius(2 * u))
                if (scene.poolPump) {
                    for (k in 0..1) {
                        val wy = pool.top + (1.5f + k * 2f) * u
                        val wave = Path().apply {
                            moveTo(pool.left + 3 * u, wy)
                            quadraticTo(pool.left + 8 * u, wy - 2.5f * u, pool.left + 13 * u, wy)
                            quadraticTo(pool.left + 18 * u, wy + 2.5f * u, pool.left + 23 * u, wy)
                        }
                        drawPath(wave, c.cool, style = Stroke(1.4f * u, cap = StrokeCap.Round))
                    }
                }

                // Sprinkler: a head in the grass and an arc of drops while it waters.
                if (scene.sprinklers) {
                    drawRect(c.muted, Offset(sx - 1.5f * u, horizonY - 4 * u), Size(3 * u, 4 * u))
                    drawPath(spray, c.cool.copy(alpha = 0.5f), style = Stroke(1.2f * u, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(1.5f * u, 3 * u))))
                    listOf(-9f to -9f, -3f to -14f, 4f to -13f, 10f to -8f).forEach { (dx, dy) -> drawCircle(c.cool, 1.4f * u, Offset(sx + dx * u, horizonY + dy * u)) }
                }

                // Radio: a quaver (head, stem, flag) next to the roof.
                if (scene.radio) {
                    drawOval(c.accent, Offset(noteX - 4 * u, noteY - 2.5f * u), Size(5.5f * u, 4 * u))
                    drawLine(c.accent, Offset(noteX + 1.2f * u, noteY), Offset(noteX + 1.2f * u, noteY - 12 * u), 1.4f * u)
                    drawLine(c.accent, Offset(noteX + 1.2f * u, noteY - 12 * u), Offset(noteX + 5.5f * u, noteY - 8 * u), 1.4f * u, StrokeCap.Round)
                }

                if (scene.main.riseMs != null) drawCircle(if (scene.night) c.fg else c.accent, 3 * u, Offset(left, horizonY))
                if (scene.main.setMs != null) drawCircle(if (scene.night) c.muted else c.warm, 3 * u, Offset(right, horizonY))
            }
        },
    )
}
