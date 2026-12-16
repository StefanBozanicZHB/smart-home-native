package zhb.company.smart_home.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import zhb.company.smart_home.R
import zhb.company.smart_home.ui.format.Durations
import zhb.company.smart_home.ui.format.staleText
import zhb.company.smart_home.ui.theme.AppTheme
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke

/*
 * Shared dashboard building blocks for every screen of the redesign. Colors come only from
 * MaterialTheme.colorScheme and AppTheme.status, so light and dark themes stay consistent.
 */

val CardShape = RoundedCornerShape(16.dp)
val TileShape = RoundedCornerShape(12.dp)
private val SwitchRowHeight = 32.dp

/**
 * Screen title row under the status bar. Main tabs have no [onBack]; screens opened from a tab
 * (details, reports, sensors) pass it and get a back arrow on the left.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    horizontalPadding: Dp = 16.dp,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 12.dp),
    ) {
        // The arrow and the title are pulled left so the arrow lines up with the cards below; the
        // touch target stays 48 dp.
        val shift = if (onBack != null) (-12).dp else 0.dp
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = shift)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.nav_back))
            }
        }
        Column(modifier = Modifier.weight(1f).offset(x = shift)) {
            if (subtitle != null) {
                AnimatedNumber(subtitle) { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        trailing()
    }
}

/** A flat card on the container color. Clickable when [onClick] is set. */
@Composable
fun DashboardCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shapeModifier = modifier.fillMaxWidth()
    if (onClick != null) {
        Surface(onClick = onClick, shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = shapeModifier) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    } else {
        Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = shapeModifier) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

/** Small icon + label at the top of a card, with an optional element on the right (chip, switch). */
@Composable
fun CardHeader(icon: ImageVector, title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(modifier = Modifier.padding(start = 6.dp).weight(1f)) {
            AnimatedText(title) { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}

enum class Tone { ACTIVE, NEUTRAL, WARNING, DANGER }

@Composable
private fun toneColors(tone: Tone): Pair<Color, Color> {
    val s = AppTheme.status
    return when (tone) {
        Tone.ACTIVE -> s.activeContainer to s.onActiveContainer
        Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
        Tone.WARNING -> s.warningContainer to s.onWarningContainer
        Tone.DANGER -> s.dangerContainer to s.onDangerContainer
    }
}

@Composable
fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val (bg, fg) = toneColors(tone)
    Surface(color = animatedColor(bg, "chipBg"), shape = RoundedCornerShape(50), modifier = modifier) {
        // A new text fades in and the chip resizes smoothly ("Povezano" -> "Nije povezano").
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn(Motion.standard()) togetherWith fadeOut(Motion.standard(Motion.SHORT_MS)) },
            label = "chipText",
        ) { shown ->
            Text(
                shown,
                style = MaterialTheme.typography.labelMedium,
                color = animatedColor(fg, "chipFg"),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * A big number with a muted label above and an optional line below, e.g. "Napolju / 3.5° / 81 %".
 * With [staleSince] the value is grayed and the line below says since when it has not changed.
 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    valueColor: Color = Color.Unspecified,
    staleSince: Long? = null,
) {
    Surface(shape = TileShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            val shownColor = if (staleSince != null) staleValueColor() else valueColor
            AnimatedNumber(value) { Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = shownColor, maxLines = 1) }
            if (staleSince != null) {
                Text(staleText(staleSince), style = MaterialTheme.typography.labelMedium, color = AppTheme.status.warning, maxLines = 2)
            } else if (detail != null) {
                AnimatedNumber(detail) { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
        }
    }
}

/** Color of a value that is no longer current (see [StatTile]). */
@Composable
fun staleValueColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)

/** Value in the large display style used inside cards ("21,5°"); a change is animated. */
@Composable
fun BigValue(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Box(modifier) {
        AnimatedNumber(text) { Text(it, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = color) }
    }
}

/**
 * Automatic switch-off of a [DeviceTile]: [choices] in minutes, [leftSeconds] while it counts down.
 * [onPick] switches the device on (or keeps it on) for the chosen minutes; null keeps it on without
 * a timer.
 */
class TileTimer(val choices: List<Int>, val leftSeconds: Int?, val onPick: (Int?) -> Unit)

/**
 * A switchable device. The whole tile toggles; it is highlighted while on. When [enabled] is false
 * (its node is offline) it shows [disabledReason] instead of [detail] and does not toggle.
 * With [timer] the tile also has a button that picks, and then shows, the time until switch-off.
 * [offColor] is for tiles that lie on a card, where the default would blend in.
 */
@Composable
fun DeviceTile(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    disabledReason: String? = null,
    timer: TileTimer? = null,
    offColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    val s = AppTheme.status
    val bg = animatedColor(if (on && enabled) s.activeContainer else offColor, "tileBg")
    val fg = animatedColor(if (on && enabled) s.onActiveContainer else MaterialTheme.colorScheme.onSurface, "tileFg")
    val stateText = if (on) "uključeno" else "isključeno"
    Surface(
        shape = TileShape,
        color = bg,
        modifier = modifier
            .semantics { stateDescription = stateText }
            // Before clickable: the press highlight must have the tile's shape, not a square one.
            .clip(TileShape)
            .clickable(enabled = enabled, role = Role.Switch) { onToggle(!on) },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(SwitchRowHeight)) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = null, enabled = enabled, modifier = Modifier.scale(0.8f))
            }
            AnimatedText(label) { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            // "gasi se za …", "čeka čvor…" come and go: the line opens instead of jumping in.
            Appearing(if (!enabled) disabledReason else detail) { second ->
                Text(
                    second,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (!enabled) s.danger else fg.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (timer != null) {
                // Keeps the buttons of a row of tiles on one line when only one has a detail.
                Spacer(modifier = Modifier.weight(1f))
                TimerButton(timer, label, on, enabled, fg)
            }
        }
    }
}

/** "Tajmer" or, while counting down, "još 45 min"; opens the choice of durations. */
@Composable
private fun TimerButton(timer: TileTimer, deviceLabel: String, on: Boolean, enabled: Boolean, color: Color) {
    var open by remember { mutableStateOf(false) }
    val left = timer.leftSeconds?.takeIf { on && enabled }?.let { Durations.compact(it.toLong()) }
    val text = if (left != null) stringResource(R.string.timer_left, left) else stringResource(R.string.timer)
    val description = stringResource(R.string.timer_desc, deviceLabel) + if (left != null) ", " + stringResource(R.string.garden_off_in, left) else ""
    val content = if (enabled) color else color.copy(alpha = 0.38f)
    Box {
        // The touch target is 48 dp high (Surface enforces it); the pill itself is smaller.
        Surface(
            onClick = { open = true },
            enabled = enabled,
            shape = RoundedCornerShape(50),
            color = content.copy(alpha = if (left != null) 0.16f else 0.08f),
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                if (enabled) onClick { open = true; true } else disabled()
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
                Icon(Icons.Outlined.Timer, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
                Box(modifier = Modifier.padding(start = 6.dp)) {
                    AnimatedNumber(text) {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            timer.choices.forEach { minutes ->
                val duration = Durations.compact(minutes * 60L)
                DropdownMenuItem(
                    text = { Text(stringResource(if (on) R.string.timer_off_in else R.string.garden_on_for, duration)) },
                    onClick = {
                        open = false
                        timer.onPick(minutes)
                    },
                )
            }
            if (left != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.timer_none)) },
                    onClick = {
                        open = false
                        timer.onPick(null)
                    },
                )
            }
        }
    }
}

/** A device or place that opens a screen instead of toggling (e.g. "Ulazna vrata", "Prskalice"). */
@Composable
fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    Surface(onClick = onClick, shape = TileShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Same height as the switch row of DeviceTile, so labels line up across a row of tiles.
            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.height(SwitchRowHeight)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                AnimatedNumber(detail) { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) }
            }
        }
    }
}

/** Full-width warning/error strip shown only while the problem exists. */
@Composable
fun AlertBanner(icon: ImageVector, text: String, tone: Tone, modifier: Modifier = Modifier, detail: String? = null) {
    val (toneBg, toneFg) = toneColors(tone)
    val bg = animatedColor(toneBg, "bannerBg")
    val fg = animatedColor(toneFg, "bannerFg")
    Surface(shape = TileShape, color = bg, modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.padding(start = 10.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = fg)
                Appearing(detail) { Text(it, style = MaterialTheme.typography.labelMedium, color = fg) }
            }
        }
    }
}

/** One-line summary of something that is idle right now (e.g. heating in summer), with an action. */
@Composable
fun CompactRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(onClick = onClick, shape = TileShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 4.dp).padding(vertical = 4.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp).weight(1f).padding(vertical = 8.dp))
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel) }
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
}

/** Muted section label between groups of cards ("Uključeno (2)"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        trailing()
    }
}

/**
 * How many tiles fit side by side for the current font size: [max] normally, fewer when the user
 * enlarges the system font, so labels and values keep room instead of being cut off.
 */
@Composable
fun adaptiveColumns(max: Int): Int {
    val fontScale = LocalDensity.current.fontScale
    return when {
        fontScale >= 1.8f -> 1
        fontScale >= 1.3f -> minOf(max, 2)
        else -> max
    }.coerceAtLeast(1)
}

/**
 * Tiles in rows of [columns]; every tile in a row gets the same height (the tallest one's), and a
 * short last row keeps the same tile width.
 */
@Composable
fun TileGrid(
    columns: Int,
    tiles: List<@Composable (Modifier) -> Unit>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            ) {
                row.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** True when the system font is enlarged enough that side-by-side layouts should stack. */
@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= 1.3f

/**
 * Pick one of a few options. A segmented row while the labels fit; with a large system font (or
 * [grid]: options too many or too long for one row) they become a grid of tiles in [columns] so
 * no label is cut off. In the grid a choice that is not in effect now ([active] false, e.g. the mode
 * of a unit that is off) is only outlined.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    grid: Boolean = false,
    columns: Int = 2,
    active: Boolean = true,
) {
    if (!grid && !isLargeFont()) {
        SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    icon = {},
                    label = { Text(label, maxLines = 1) },
                )
            }
        }
    } else {
        TileGrid(
            columns = if (isLargeFont()) 2 else columns,
            modifier = modifier,
            tiles = options.map { (value, label) ->
                { m: Modifier ->
                    val isSelected = value == selected
                    val filled = isSelected && active
                    Surface(
                        onClick = { onSelect(value) },
                        enabled = enabled,
                        shape = TileShape,
                        color = animatedColor(if (filled) AppTheme.status.activeContainer else MaterialTheme.colorScheme.surfaceContainerHighest, "choiceBg"),
                        border = if (isSelected && !active) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = m.semantics { this.selected = isSelected },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = animatedColor(if (filled) AppTheme.status.onActiveContainer else MaterialTheme.colorScheme.onSurface, "choiceFg"),
                            )
                        }
                    }
                }
            },
        )
    }
}
