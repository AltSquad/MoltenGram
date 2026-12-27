package dev.supergooey.materialglass.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.inlineGlass
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlin.math.roundToInt

/** Labels are in [contentColor], and in [selectedContentColor] where the pill is over them. */
@Immutable
data class GlassSegmentedControlColors(
    val containerColor: Color,
    val contentColor: Color,
    val selectedContainerColor: Color,
    val selectedContentColor: Color,
    val disabledContainerColor: Color,
    val disabledSelectedContainerColor: Color,
    val disabledContentColor: Color,
)

object GlassSegmentedControlDefaults {
    val Height = 44.dp

    /** Between the container's edge and the pill. */
    val Padding = 4.dp

    /** Either side of a segment's content. */
    val SegmentPadding = 16.dp

    val IconSpacing = 6.dp

    const val TintAlpha = 0.75f

    /** The pill's tint: enough of the accent that the labels on it stay readable. */
    const val PillAlpha = 0.9f

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Height)
    val PillAppearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Height - Padding * 2)

    val LeadingSpec: AnimationSpec<Float> = GlassMotion.SelectionLeading.spec()
    val TrailingSpec: AnimationSpec<Float> = GlassMotion.SelectionTrailing.spec()

    val labelStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
        selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
        disabledContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledSelectedContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassSegmentedControlColors(
        containerColor = containerColor,
        contentColor = contentColor,
        selectedContainerColor = selectedContainerColor,
        selectedContentColor = selectedContentColor,
        disabledContainerColor = disabledContainerColor,
        disabledSelectedContainerColor = disabledSelectedContainerColor,
        disabledContentColor = disabledContentColor,
    )
}

/**
 * One of a few, in one piece of glass: equal segments with an accent pill
 * that slides to the chosen one, its front edge ahead of its back edge. The
 * labels change color exactly where the pill's edge passes over them.
 *
 * Tap a segment or slide a finger across them, with a tick for each. The
 * pill presses as every glass piece does while it's held.
 *
 * For actions that toggle on their own, use [GlassButtonGroup]; to switch
 * between tools in a toolbar, the toolbar's own items.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 *
 * @param segment a segment's content: an icon, a label, or both. It's
 * composed twice, once for each color, so keep it free of state and effects.
 */
@Composable
fun GlassScope.GlassSegmentedControl(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    count: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassSegmentedControlColors = GlassSegmentedControlDefaults.colors(),
    appearance: GlassAppearance = GlassSegmentedControlDefaults.Appearance,
    tintAlpha: Float = GlassSegmentedControlDefaults.TintAlpha,
    segmentPadding: Dp = GlassSegmentedControlDefaults.SegmentPadding,
    segment: @Composable RowScope.(index: Int) -> Unit,
) {
    val d = GlassSegmentedControlDefaults
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelected by rememberUpdatedState(selectedIndex)
    // In segments.
    val edges = remember { TravelEdges(selectedIndex.toFloat()) }
    LaunchedEffect(selectedIndex) {
        edges.travelTo(selectedIndex.toFloat(), d.LeadingSpec, d.TrailingSpec)
    }
    // The segment under the finger. Only the pill presses, so only while it's the pill's.
    var held by remember { mutableIntStateOf(-1) }
    val press = rememberHeldMotion(held >= 0 && held == selectedIndex)
    val pillHeight = d.Height - d.Padding * 2

    val pill = remember { PillBounds() }
    val pillPath = remember { Path() }
    /** The pill's outline as drawn, in the px of the layer the labels are on. */
    fun outline(density: androidx.compose.ui.unit.Density): Path = with(density) {
        val scale = press.scale
        val radius = press.corner(pillHeight / 2, pillHeight).toPx() * scale
        pillPath.rewind()
        pillPath.addRoundRect(RoundRect(pill.scaled(scale), CornerRadius(radius)))
        pillPath
    }

    val pillColor = if (enabled) colors.selectedContainerColor.fade(d.PillAlpha) else colors.disabledSelectedContainerColor
    val contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    val selectedContentColor = if (enabled) colors.selectedContentColor else colors.disabledContentColor
    val pillAppearance = remember(appearance) {
        val base = d.Appearance
        val bevelScale = if (base.bevelWidth.value > 0f) appearance.bevelWidth.value / base.bevelWidth.value else 1f
        val extrusionScale = if (base.extrusion.value > 0f) appearance.extrusion.value / base.extrusion.value else 1f
        val strengthScale = if (base.strength > 0f) appearance.strength / base.strength else 1f
        val aberrationScale = if (base.aberration > 0f) appearance.aberration / base.aberration else 1f
        d.PillAppearance.copy(
            bevelWidth = d.PillAppearance.bevelWidth * bevelScale,
            extrusion = d.PillAppearance.extrusion * extrusionScale,
            strength = d.PillAppearance.strength * strengthScale,
            aberration = d.PillAppearance.aberration * aberrationScale,
            blurRadius = appearance.blurRadius,
            rimStrength = appearance.rimStrength,
            rimFloor = appearance.rimFloor,
            shadeStrength = appearance.shadeStrength,
        )
    }

    @Composable
    fun Segments(color: Color, modifier: Modifier, interactive: Boolean) {
        CompositionLocalProvider(LocalContentColor provides color) {
            ProvideTextStyle(d.labelStyle) {
                SegmentRow(count, modifier) { i ->
                    Row(
                        modifier = Modifier
                            .then(
                                if (!interactive) Modifier else Modifier.selectable(
                                    selected = i == selectedIndex,
                                    interactionSource = null as MutableInteractionSource?,
                                    indication = null,
                                    enabled = enabled,
                                    role = Role.RadioButton,
                                    onClick = {
                                        if (i != currentSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        currentOnSelect(i)
                                    },
                                ),
                            )
                            .padding(horizontal = segmentPadding),
                        horizontalArrangement = Arrangement.spacedBy(d.IconSpacing, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { segment(i) }
                }
            }
        }
    }

    Layout(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .selectableGroup()
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(count, rtl) {
                    detectSweep(
                        itemAt = { position, current ->
                            val x = if (rtl) size.width - position.x else position.x
                            segmentAt(x, size.width.toFloat(), d.Padding.toPx(), count, current)
                        },
                        onDown = { held = it },
                        onEnter = {
                            held = it
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            currentOnSelect(it)
                        },
                        onUp = { held = -1 },
                    )
                },
            )
            .glass(appearance = appearance) {
                corners = GlassCorners(d.Height / 2)
                tint = if (enabled) colors.containerColor.fade(tintAlpha) else colors.disabledContainerColor
            },
        content = {
            Segments(
                color = contentColor,
                interactive = true,
                modifier = Modifier.drawWithContent {
                    clipPath(outline(this), ClipOp.Difference) { this@drawWithContent.drawContent() }
                },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .inlineGlass(pillAppearance) {
                        corners = GlassCorners(press.corner(pillHeight / 2, pillHeight))
                        scale = press.scale
                        tint = pillColor
                    },
            )
            // The same labels again in the pill's color, only where the pill is.
            Segments(
                color = selectedContentColor,
                interactive = false,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .drawWithContent { clipPath(outline(this)) { this@drawWithContent.drawContent() } },
            )
        },
    ) { (labels, pillMeasurable, selectedLabels), constraints ->
        val padding = d.Padding.roundToPx()
        val height = d.Height.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
        val inner = Constraints(
            minWidth = (constraints.minWidth - 2 * padding).coerceAtLeast(0),
            maxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - 2 * padding).coerceAtLeast(0) else Constraints.Infinity,
            minHeight = (height - 2 * padding).coerceAtLeast(0),
            maxHeight = (height - 2 * padding).coerceAtLeast(0),
        )
        val row = labels.measure(inner)
        val selectedRow = selectedLabels.measure(Constraints.fixed(row.width, row.height))
        val segmentWidth = if (count > 0) row.width.toFloat() / count else 0f
        val left = (edges.start.value * segmentWidth).roundToInt()
        val right = ((edges.end.value + 1f) * segmentWidth).roundToInt()
        val pillPlaceable = pillMeasurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), row.height))
        val x = if (rtl) row.width - right else left
        pill.set(x.toFloat(), pillPlaceable.width.toFloat(), row.height.toFloat())
        layout(row.width + 2 * padding, height) {
            row.place(padding, padding)
            if (selectedIndex in 0 until count) pillPlaceable.place(padding + x, padding)
            selectedRow.place(padding, padding)
        }
    }
}

/** Every segment as wide as the widest wants to be, or an even share of what there is. */
@Composable
private fun SegmentRow(count: Int, modifier: Modifier, segment: @Composable (Int) -> Unit) {
    Layout(content = { for (i in 0 until count) segment(i) }, modifier = modifier) { measurables, constraints ->
        val widest = measurables.maxOfOrNull { it.maxIntrinsicWidth(constraints.maxHeight) } ?: 0
        val wanted = (widest * count).coerceIn(constraints.minWidth, constraints.maxWidth)
        // From the running total, so the leftover pixels are spread out.
        val placeables = measurables.mapIndexed { i, it ->
            val width = wanted * (i + 1) / count - wanted * i / count
            it.measure(Constraints.fixed(width, constraints.maxHeight))
        }
        layout(wanted, constraints.maxHeight) {
            placeables.forEachIndexed { i, it -> it.placeRelative(wanted * i / count, 0) }
        }
    }
}

/** Where the pill was last laid out, for clipping the labels to it. The springs that move it redraw them. */
private class PillBounds {
    private var left = 0f
    private var size = Size.Zero

    fun set(left: Float, width: Float, height: Float) {
        this.left = left
        size = Size(width, height)
    }

    fun scaled(scale: Float): Rect {
        val dx = size.width * (scale - 1f) / 2f
        val dy = size.height * (scale - 1f) / 2f
        return Rect(left - dx, -dy, left + size.width + dx, size.height + dy)
    }
}

/**
 * The segment at [x] from the start of a control [width] wide, with [padding]
 * at both ends. Past the ends it stays on [current] if there is one, so a
 * finger that slides off doesn't lose it; without one it's the nearest.
 */
internal fun segmentAt(x: Float, width: Float, padding: Float, count: Int, current: Int): Int {
    if (count <= 0) return -1
    val inner = width - 2 * padding
    if (inner <= 0f) return -1
    val index = kotlin.math.floor((x - padding) / inner * count).toInt()
    return if (index in 0 until count || current < 0) index.coerceIn(0, count - 1) else current
}
