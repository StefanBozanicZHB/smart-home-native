package zhb.company.smart_home.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import zhb.company.smart_home.ui.format.Numbers
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically

/*
 * Motion shared by every screen. Rules:
 * - short (150-400 ms) and only on a change: nothing animates when a screen is first shown,
 *   since animate*AsState and AnimatedContent start at their first value;
 * - the same durations and easing everywhere;
 * - the system setting "Remove animations" (animator duration scale 0) turns them all off by
 *   itself, Compose follows it.
 */
object Motion {
    /** Small things: a color, a short label. */
    const val SHORT_MS = 150

    /** Most state changes: a tile turning on, a value changing, a block opening. */
    const val MEDIUM_MS = 250

    /** Larger movements: a screen sliding in. */
    const val LONG_MS = 400

    /** A chart drawing itself from left to right. */
    const val DRAW_MS = 700

    fun <T> standard(durationMs: Int = MEDIUM_MS): FiniteAnimationSpec<T> = tween(durationMs, easing = FastOutSlowInEasing)
}

/** [target] color, cross-faded from the previous one when it changes. */
@Composable
fun animatedColor(target: Color, label: String = "color"): Color =
    animateColorAsState(target, Motion.standard(), label = label).value

/**
 * A LazyColumn item that fades in when it appears, fades out when it goes, and slides to its new
 * place when items above it come or go. [key] must be unique and stable within the list. Items that
 * look alike share a [contentType]; by default every item is its own type, so a lazy list does not try
 * to reuse one card for a completely different one.
 */
fun LazyListScope.animatedItem(key: Any, contentType: Any = key, content: @Composable () -> Unit) {
    item(key = key, contentType = contentType) {
        Box(
            modifier = Modifier.fillMaxWidth().animateItem(
                fadeInSpec = tween(Motion.MEDIUM_MS),
                placementSpec = Motion.standard(),
                fadeOutSpec = tween(Motion.SHORT_MS),
            ),
        ) { content() }
    }
}

/** Shows [content] for [value] while it is not null; it opens and closes instead of jumping in. */
@Composable
fun <T : Any> Appearing(value: T?, content: @Composable (T) -> Unit) {
    // The last value stays drawn while the block closes.
    var last by remember { mutableStateOf(value) }
    if (value != null) last = value
    AnimatedVisibility(
        visible = value != null,
        enter = expandVertically(Motion.standard()) + fadeIn(Motion.standard()),
        exit = shrinkVertically(Motion.standard()) + fadeOut(Motion.standard(Motion.SHORT_MS)),
    ) {
        last?.let { content(it) }
    }
}

/** [content] while [visible]; it opens and closes instead of jumping in. */
@Composable
fun Appearing(visible: Boolean, content: @Composable () -> Unit) {
    Appearing(if (visible) Unit else null) { content() }
}

/**
 * A text value that cross-fades when it changes (a temperature, a time, a status line). The space
 * it takes follows the new text smoothly.
 */
@Composable
fun AnimatedText(text: String, content: @Composable (String) -> Unit) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(Motion.standard()) togetherWith fadeOut(Motion.standard(Motion.SHORT_MS)))
                .using(SizeTransform(clip = false) { _, _ -> Motion.standard() })
        },
        label = "text",
    ) { content(it) }
}

/**
 * A measured value wherever it is shown (temperature, humidity, power…): when it changes, the new
 * one fades in and moves a little, from below when it went up and from above when it went down
 * ([Numbers.magnitude]). A text without a number only cross-fades. Nothing moves while [text] stays
 * the same. Not for what changes all the time (a clock with seconds, a chart readout under a finger).
 */
@Composable
fun AnimatedNumber(text: String, contentAlignment: Alignment = Alignment.TopStart, content: @Composable (String) -> Unit) {
    AnimatedContent(
        targetState = text,
        contentAlignment = contentAlignment,
        transitionSpec = {
            val from = Numbers.magnitude(initialState)
            val to = Numbers.magnitude(targetState)
            val direction = if (from == null || to == null) 0 else to.compareTo(from)
            val enter = fadeIn(Motion.standard()) + slideInVertically(Motion.standard()) { it * direction / 2 }
            val exit = fadeOut(Motion.standard(Motion.SHORT_MS)) + slideOutVertically(Motion.standard()) { -it * direction / 2 }
            (enter togetherWith exit).using(SizeTransform(clip = false) { _, _ -> Motion.standard() })
        },
        label = "number",
    ) { content(it) }
}

/**
 * 0..1 progress of a chart drawing itself, restarted whenever [data] changes. Charts pass what
 * they show (number of points, any data at all), so a refresh of the values does not restart it.
 * Read the value only while drawing, so the animation redraws the chart without recomposing it.
 */
@Composable
fun rememberDrawProgress(data: Any?): State<Float> {
    val progress = remember { Animatable(1f) }
    // Previews and screenshot tests show the finished chart.
    if (!LocalInspectionMode.current) {
        LaunchedEffect(data) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(Motion.DRAW_MS, easing = FastOutSlowInEasing))
        }
    }
    return progress.asState()
}
