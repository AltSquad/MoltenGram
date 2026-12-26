package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.launch

/**
 * Container colors tint the glass. Unchecked it's outlined in
 * [outlineColor], since a small clear piece of glass can be hard to find;
 * checked, the outline is gone and the mark is drawn in [markColor].
 */
@Immutable
data class GlassCheckboxColors(
    val containerColor: Color,
    val checkedContainerColor: Color,
    val outlineColor: Color,
    val markColor: Color,
    val disabledContainerColor: Color,
    val disabledCheckedContainerColor: Color,
    val disabledOutlineColor: Color,
    val disabledMarkColor: Color,
)

object GlassCheckboxDefaults {
    val Size = 24.dp

    /** Unchecked: a rounded square. */
    val Corner = 7.dp

    /** Checked: rounder. State is shape, but it stays clear of a radio button's circle. */
    val CheckedCorner = 9.dp

    val OutlineWidth = 1.5.dp
    val MarkWidth = 2.5.dp

    const val TintAlpha = 0.75f

    /** The fraction of checking after which the mark starts to draw itself: the glass fills first. */
    const val MarkDelay = 0.25f

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Size)

    /** The fill, the corners and the mark all run on this. */
    val CheckedSpec: AnimationSpec<Float> = GlassMotion.Checked.spec()

    /** A tick bending into a dash, and back. */
    val DashSpec: AnimationSpec<Float> = GlassMotion.SelectionResize.spec()

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        checkedContainerColor: Color = MaterialTheme.colorScheme.primary,
        outlineColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        markColor: Color = MaterialTheme.colorScheme.onPrimary,
        disabledContainerColor: Color = Color.Transparent,
        disabledCheckedContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
        disabledOutlineColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
        disabledMarkColor: Color = MaterialTheme.colorScheme.surface,
    ) = GlassCheckboxColors(
        containerColor = containerColor,
        checkedContainerColor = checkedContainerColor,
        outlineColor = outlineColor,
        markColor = markColor,
        disabledContainerColor = disabledContainerColor,
        disabledCheckedContainerColor = disabledCheckedContainerColor,
        disabledOutlineColor = disabledOutlineColor,
        disabledMarkColor = disabledMarkColor,
    )
}

/**
 * A glass checkbox: a rounded square of clear glass that fills with the
 * accent and rounds off as it's checked, while the tick draws itself on from
 * its short end. Unchecking plays it backwards. Pressed, it squishes and
 * grows as every piece does.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass] for a row in a list.
 *
 * @param onCheckedChange null to only show the state, when the whole row it
 * sits in is what's toggled.
 */
@Composable
fun GlassScope.GlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassCheckboxColors = GlassCheckboxDefaults.colors(),
    appearance: GlassAppearance = GlassCheckboxDefaults.Appearance,
    tintAlpha: Float = GlassCheckboxDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) = GlassTriStateCheckbox(
    state = ToggleableState(checked),
    onClick = if (onCheckedChange != null) {
        { onCheckedChange(!checked) }
    } else {
        null
    },
    modifier = modifier,
    enabled = enabled,
    colors = colors,
    appearance = appearance,
    tintAlpha = tintAlpha,
    interactionSource = interactionSource,
)

/**
 * [GlassCheckbox] with a third state, for a parent of checkboxes that don't
 * agree: a dash. The tick bends flat into it, and back.
 */
@Composable
fun GlassScope.GlassTriStateCheckbox(
    state: ToggleableState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassCheckboxColors = GlassCheckboxDefaults.colors(),
    appearance: GlassAppearance = GlassCheckboxDefaults.Appearance,
    tintAlpha: Float = GlassCheckboxDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val d = GlassCheckboxDefaults
    val press = rememberPressMotion(interactionSource)
    // 0 = off, 1 = filled and marked.
    val mark = remember { Animatable(if (state == ToggleableState.Off) 0f else 1f) }
    // 0 = tick, 1 = dash.
    val dash = remember { Animatable(if (state == ToggleableState.Indeterminate) 1f else 0f) }
    LaunchedEffect(state) {
        launch { mark.animateTo(if (state == ToggleableState.Off) 0f else 1f, d.CheckedSpec) }
        if (state != ToggleableState.Off) {
            val target = if (state == ToggleableState.Indeterminate) 1f else 0f
            // With nothing drawn yet, there's nothing to bend.
            if (mark.value <= d.MarkDelay) dash.snapTo(target) else dash.animateTo(target, d.DashSpec)
        }
    }
    val haptics = LocalHapticFeedback.current
    val input = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .minimumInteractiveComponentSize()
            .triStateToggleable(
                state = state,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = {
                    haptics.performHapticFeedback(
                        if (state == ToggleableState.On) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                    )
                    onClick()
                },
            )
    }
    val off = if (enabled) colors.containerColor.fade(tintAlpha) else colors.disabledContainerColor
    val on = if (enabled) colors.checkedContainerColor.fade(tintAlpha) else colors.disabledCheckedContainerColor
    val outline = if (enabled) colors.outlineColor else colors.disabledOutlineColor
    val markColor = if (enabled) colors.markColor else colors.disabledMarkColor

    fun restCorner() = lerp(d.Corner, d.CheckedCorner, mark.value)
    Box(
        modifier = modifier
            .then(input)
            .requiredSize(d.Size)
            .glass(appearance = appearance) {
                corners = GlassCorners(press.corner(restCorner(), d.Size))
                scale = press.scale
                tint = lerp(off, on, mark.value.coerceIn(0f, 1f))
            }
            .drawBehind {
                scale(press.scale) {
                    drawOutline(outline.fade(1f - mark.value.coerceIn(0f, 1f)), d.OutlineWidth, press.corner(restCorner(), d.Size))
                    drawMark(
                        color = markColor,
                        width = d.MarkWidth,
                        dash = dash.value,
                        drawn = GlassMotion.phase(mark.value, d.MarkDelay, 1f),
                    )
                }
            },
    )
}

/** A hairline just inside the node's edge. */
internal fun DrawScope.drawOutline(color: Color, width: Dp, corner: Dp) {
    if (color.alpha <= 0f) return
    val w = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2f, w / 2f),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius((corner.toPx() - w / 2f).coerceAtLeast(0f)),
        style = Stroke(w),
    )
}

/** The tick (or dash) filling the node, up to [drawn] of its length. */
internal fun DrawScope.drawMark(color: Color, width: Dp, dash: Float, drawn: Float) {
    val points = MarkShape.points(dash, drawn)
    if (points.size < 2) return
    val path = androidx.compose.ui.graphics.Path().apply {
        points.forEachIndexed { i, p ->
            val x = p.x * size.width
            val y = p.y * size.height
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
    drawPath(path, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A checkmark as three points in a unit square, that can flatten into a dash and draw itself on. */
internal object MarkShape {
    private val Tick = listOf(Offset(0.27f, 0.52f), Offset(0.44f, 0.68f), Offset(0.74f, 0.35f))
    private val Dash = listOf(Offset(0.28f, 0.5f), Offset(0.5f, 0.5f), Offset(0.72f, 0.5f))

    /**
     * The line from its start up to [drawn] (0 to 1) of its length. Empty at
     * 0. [dash] can overshoot past either end: it bends a little further.
     */
    fun points(dash: Float, drawn: Float): List<Offset> {
        if (drawn <= 0f) return emptyList()
        val corners = Tick.zip(Dash) { a, b -> a + (b - a) * dash }
        val lengths = corners.zipWithNext { a, b -> (b - a).getDistance() }
        var left = lengths.sum() * drawn.coerceAtMost(1f)
        val points = mutableListOf(corners.first())
        for (i in lengths.indices) {
            if (left <= 0f) break
            val part = (left / lengths[i]).coerceAtMost(1f)
            points += corners[i] + (corners[i + 1] - corners[i]) * part
            left -= lengths[i]
        }
        return points
    }
}
