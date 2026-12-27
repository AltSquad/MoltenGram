package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.inlineGlass
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * [ringColor] tints the ring's glass and [beadColor] the bead in the chosen
 * one. The outline goes from [outlineColor] to [beadColor] as it's chosen.
 */
@Immutable
data class GlassRadioColors(
    val ringColor: Color,
    val beadColor: Color,
    val outlineColor: Color,
    val contentColor: Color,
    val disabledRingColor: Color,
    val disabledBeadColor: Color,
    val disabledOutlineColor: Color,
    val disabledContentColor: Color,
)

object GlassRadioDefaults {
    val Size = 24.dp
    val BeadSize = 12.dp
    val OutlineWidth = 1.5.dp

    /** A [GlassRadioGroup] row: M3's minimum touch target. */
    val RowHeight = 48.dp

    /** Between a row's ring and its label. */
    val LabelSpacing = 12.dp

    const val TintAlpha = 0.75f

    /** The bead is small, so its tint is nearly solid. */
    const val BeadAlpha = 0.92f

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Size)
    val BeadAppearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(BeadSize)

    /** The bead growing in a lone radio button. */
    val PopSpec: AnimationSpec<Float> = GlassMotion.Pop.spec()

    /** The bead shrinking away in one: no bounce into nothing. */
    val ShrinkSpec: AnimationSpec<Float> = GlassMotion.QuickCollapse.spec()

    /** In a group, the edge of the bead in front... */
    val LeadingSpec: AnimationSpec<Float> = GlassMotion.SelectionLeading.spec()

    /** ...and the edge behind. */
    val TrailingSpec: AnimationSpec<Float> = GlassMotion.SelectionTrailing.spec()

    @Composable
    fun colors(
        ringColor: Color = MaterialTheme.colorScheme.primaryContainer,
        beadColor: Color = MaterialTheme.colorScheme.primary,
        outlineColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onSurface,
        disabledRingColor: Color = Color.Transparent,
        disabledBeadColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
        disabledOutlineColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
        disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassRadioColors(
        ringColor = ringColor,
        beadColor = beadColor,
        outlineColor = outlineColor,
        contentColor = contentColor,
        disabledRingColor = disabledRingColor,
        disabledBeadColor = disabledBeadColor,
        disabledOutlineColor = disabledOutlineColor,
        disabledContentColor = disabledContentColor,
    )
}

/**
 * A glass radio button on its own: a glass ring whose bead pops up out of
 * its center when it's chosen. In a column of options use [GlassRadioGroup],
 * where one bead travels between the rings instead.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass] for a row in a list.
 *
 * @param onClick null to only show the state, when the whole row it sits in
 * is what's chosen.
 */
@Composable
fun GlassScope.GlassRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassRadioColors = GlassRadioDefaults.colors(),
    appearance: GlassAppearance = GlassRadioDefaults.Appearance,
    tintAlpha: Float = GlassRadioDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val d = GlassRadioDefaults
    val press = rememberPressMotion(interactionSource)
    val chosen = remember { Animatable(if (selected) 1f else 0f) }
    LaunchedEffect(selected) {
        chosen.animateTo(if (selected) 1f else 0f, if (selected) d.PopSpec else d.ShrinkSpec)
    }
    val input = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .minimumInteractiveComponentSize()
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
    }
    val beadColor = if (enabled) colors.beadColor.fade(d.BeadAlpha) else colors.disabledBeadColor
    val beadAppearance = remember(appearance) { scaledRadioBeadAppearance(appearance) }
    Box(
        modifier = modifier
            .then(input)
            .radioRing(this, colors, enabled, tintAlpha, appearance, press) { chosen.value },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(d.BeadSize)
                .inlineGlass(beadAppearance) {
                    corners = GlassCorners(d.BeadSize / 2)
                    scale = chosen.value.coerceAtLeast(0f) * press.scale
                    tint = beadColor
                },
        )
    }
}

/**
 * A column of options with one bead between them: choosing another option
 * sends the bead over to it, its front edge ahead of its back edge, so it
 * stretches out of one ring and pulls itself into the next.
 *
 * Tap a row, or slide a finger over the rows: the bead keeps up, with a tick
 * per row. In a list that scrolls, a drag scrolls the list instead.
 *
 * @param selectedIndex which of the [count] options is chosen; -1 for none.
 * @param option an option's label, in the row beside its ring.
 */
@Composable
fun GlassScope.GlassRadioGroup(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    count: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassRadioColors = GlassRadioDefaults.colors(),
    appearance: GlassAppearance = GlassRadioDefaults.Appearance,
    tintAlpha: Float = GlassRadioDefaults.TintAlpha,
    option: @Composable (index: Int) -> Unit,
) {
    val d = GlassRadioDefaults
    val haptics = LocalHapticFeedback.current
    val currentOnSelect by rememberUpdatedState(onSelect)
    // In rows: each edge of the bead is at some fraction of the way down.
    val edges = remember { TravelEdges(selectedIndex.coerceAtLeast(0).toFloat()) }
    val shown = remember { Animatable(if (selectedIndex >= 0) 1f else 0f) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex < 0) {
            shown.animateTo(0f, d.ShrinkSpec)
        } else if (shown.value <= 0f) {
            // Out of nothing: it pops up in its ring instead of traveling there.
            edges.snapTo(selectedIndex.toFloat())
            shown.animateTo(1f, d.PopSpec)
        } else {
            // A quick change of mind can catch it still shrinking away.
            if (shown.targetValue < 1f || shown.value < 1f) shown.snapTo(1f)
            edges.travelTo(selectedIndex.toFloat(), d.LeadingSpec, d.TrailingSpec)
        }
    }
    val rowBottoms = remember(count) { IntArray(count) }
    // The row under the finger while sweeping, so its ring is the pressed one.
    var held by remember { mutableIntStateOf(-1) }
    val beadColor = if (enabled) colors.beadColor.fade(d.BeadAlpha) else colors.disabledBeadColor
    val beadAppearance = remember(appearance) { scaledRadioBeadAppearance(appearance) }

    Layout(
        modifier = modifier
            .selectableGroup()
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(count) {
                    detectSweep(
                        itemAt = { position, current ->
                            if (position.y < 0f || position.y >= size.height) {
                                current
                            } else {
                                rowBottoms.indexOfFirst { position.y < it }
                            }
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
            ),
        content = {
            for (i in 0 until count) {
                val press = rememberHeldMotion(held == i)
                Box(
                    modifier = Modifier.selectable(
                        selected = i == selectedIndex,
                        interactionSource = null,
                        indication = null,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(i) },
                    ),
                    contentAlignment = Alignment.CenterStart,
                    propagateMinConstraints = true,
                ) {
                    RadioRow(
                        ring = {
                            Box(
                                Modifier.radioRing(this@GlassRadioGroup, colors, enabled, tintAlpha, appearance, press) {
                                    // How much of the bead is here, for the outline.
                                    shown.value * (1f - kotlin.math.abs(edges.center - i)).coerceIn(0f, 1f)
                                },
                            )
                        },
                        label = {
                            CompositionLocalProvider(
                                LocalContentColor provides if (enabled) colors.contentColor else colors.disabledContentColor,
                            ) { option(i) }
                        },
                    )
                }
            }
            // Last, so it's on top of the rings it travels between.
            Box(
                Modifier
                    .fillMaxSize()
                    .glass(appearance = beadAppearance) {
                        corners = GlassCorners(d.BeadSize / 2)
                        scale = shown.value.coerceAtLeast(0f)
                        tint = beadColor
                    },
            )
        },
    ) { measurables, constraints ->
        val rows = measurables.subList(0, count).map {
            it.measure(Constraints(minWidth = constraints.minWidth, maxWidth = constraints.maxWidth, minHeight = d.RowHeight.roundToPx()))
        }
        val width = rows.maxOfOrNull { it.width } ?: 0
        val height = rows.sumOf { it.height }
        var y = 0
        val centers = FloatArray(count)
        rows.forEachIndexed { i, row ->
            centers[i] = y + row.height / 2f
            y += row.height
            rowBottoms[i] = y
        }
        val side = d.BeadSize.toPx()
        val inset = (d.Size.toPx() - side) / 2f
        val top = centers.at(edges.start.value) - side / 2f
        val bottom = centers.at(edges.end.value) + side / 2f
        val beadTop = top.roundToInt()
        val bead = measurables[count].measure(
            Constraints.fixed(side.roundToInt(), (bottom.roundToInt() - beadTop).coerceAtLeast(0)),
        )
        layout(width, height) {
            var rowTop = 0
            rows.forEach {
                it.placeRelative(0, rowTop)
                rowTop += it.height
            }
            if (count > 0) bead.placeRelative(inset.roundToInt(), beadTop)
        }
    }
}

/** A ring, then its label in what's left. */
@Composable
private fun RadioRow(ring: @Composable () -> Unit, label: @Composable () -> Unit) {
    Layout(
        content = {
            Box { ring() }
            Box { label() }
        },
    ) { (ringMeasurable, labelMeasurable), constraints ->
        val ringPlaceable = ringMeasurable.measure(Constraints())
        val labelX = ringPlaceable.width + GlassRadioDefaults.LabelSpacing.roundToPx()
        val labelMax = if (constraints.hasBoundedWidth) (constraints.maxWidth - labelX).coerceAtLeast(0) else Constraints.Infinity
        val labelPlaceable = labelMeasurable.measure(Constraints(maxWidth = labelMax))
        val width = (labelX + labelPlaceable.width).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = maxOf(ringPlaceable.height, labelPlaceable.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            ringPlaceable.placeRelative(0, (height - ringPlaceable.height) / 2)
            labelPlaceable.placeRelative(labelX, (height - labelPlaceable.height) / 2)
        }
    }
}

/** The glass ring, and its outline, which takes the bead's color as [chosen] nears 1. */
private fun Modifier.radioRing(
    glassScope: GlassScope,
    colors: GlassRadioColors,
    enabled: Boolean,
    tintAlpha: Float,
    appearance: GlassAppearance,
    press: PressMotion,
    chosen: () -> Float,
): Modifier {
    val size = GlassRadioDefaults.Size
    val outlineOff = if (enabled) colors.outlineColor else colors.disabledOutlineColor
    val outlineOn = if (enabled) colors.beadColor else colors.disabledOutlineColor
    return with(glassScope) {
        this@radioRing
            .requiredSize(size)
            .glass(appearance = appearance) {
                corners = GlassCorners(press.corner(size / 2, size))
                scale = press.scale
                tint = if (enabled) colors.ringColor.fade(tintAlpha) else colors.disabledRingColor
            }
            .drawBehind {
                scale(press.scale) {
                    drawOutline(
                        color = lerp(outlineOff, outlineOn, chosen().coerceIn(0f, 1f)),
                        width = GlassRadioDefaults.OutlineWidth,
                        corner = press.corner(size / 2, size),
                    )
                }
            }
    }
}

private fun scaledRadioBeadAppearance(appearance: GlassAppearance): GlassAppearance {
    val d = GlassRadioDefaults
    val base = d.Appearance
    val bevelScale = if (base.bevelWidth.value > 0f) appearance.bevelWidth.value / base.bevelWidth.value else 1f
    val extrusionScale = if (base.extrusion.value > 0f) appearance.extrusion.value / base.extrusion.value else 1f
    val strengthScale = if (base.strength > 0f) appearance.strength / base.strength else 1f
    val aberrationScale = if (base.aberration > 0f) appearance.aberration / base.aberration else 1f
    val blurScale = if (base.blurRadius.value > 0f) appearance.blurRadius.value / base.blurRadius.value else 1f
    return d.BeadAppearance.copy(
        bevelWidth = d.BeadAppearance.bevelWidth * bevelScale,
        extrusion = d.BeadAppearance.extrusion * extrusionScale,
        strength = d.BeadAppearance.strength * strengthScale,
        aberration = d.BeadAppearance.aberration * aberrationScale,
        blurRadius = if (base.blurRadius.value > 0f) d.BeadAppearance.blurRadius * blurScale else appearance.blurRadius,
        rimStrength = appearance.rimStrength,
        rimFloor = appearance.rimFloor,
        shadeStrength = appearance.shadeStrength,
    )
}

/** The value at a fractional [index], carrying on in a straight line past either end. */
internal fun FloatArray.at(index: Float): Float {
    if (isEmpty()) return 0f
    if (size == 1) return this[0]
    val i = floor(index).toInt().coerceIn(0, size - 2)
    return this[i] + (this[i + 1] - this[i]) * (index - i)
}
