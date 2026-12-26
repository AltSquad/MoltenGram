package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The rail is plain color, not glass: it's what the thumb bends. */
@Immutable
data class GlassSliderColors(
    val activeTrackColor: Color,
    val inactiveTrackColor: Color,
    val activeTickColor: Color,
    val inactiveTickColor: Color,
    val thumbColor: Color,
    val disabledActiveTrackColor: Color,
    val disabledInactiveTrackColor: Color,
    val disabledThumbColor: Color,
)

object GlassSliderDefaults {
    val Height = 48.dp
    val TrackHeight = 8.dp
    val TickSize = 3.dp

    /** Wider than tall, so there's a length of rail to see through it. */
    val ThumbWidth = 40.dp
    val ThumbHeight = 28.dp

    /** The thumb's tint at rest: a solid bead. */
    const val ThumbAlpha = 0.96f

    /** Its tint while held: the rail shows through, the bead keeps its color. */
    const val HeldThumbAlpha = 0.7f

    /** The bead's shadow, which lifts it off a rail of its own color. A held thumb has none. */
    const val ThumbShadowAlpha = 0.18f
    val ThumbShadowSize = 4.dp

    val ThumbAppearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(ThumbHeight)

    /** The front edge of a thumb sent somewhere by a tap or a step. */
    val LeadingSpec: AnimationSpec<Float> = GlassMotion.SelectionLeading.spec()

    /** Its back edge. */
    val TrailingSpec: AnimationSpec<Float> = GlassMotion.SelectionTrailing.spec()

    @Composable
    fun colors(
        activeTrackColor: Color = MaterialTheme.colorScheme.primary,
        inactiveTrackColor: Color = MaterialTheme.colorScheme.primaryContainer,
        activeTickColor: Color = MaterialTheme.colorScheme.onPrimary,
        inactiveTickColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        thumbColor: Color = activeTrackColor,
        disabledActiveTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
        disabledInactiveTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledThumbColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassSliderColors(
        activeTrackColor = activeTrackColor,
        inactiveTrackColor = inactiveTrackColor,
        activeTickColor = activeTickColor,
        inactiveTickColor = inactiveTickColor,
        thumbColor = thumbColor,
        disabledActiveTrackColor = disabledActiveTrackColor,
        disabledInactiveTrackColor = disabledInactiveTrackColor,
        disabledThumbColor = disabledThumbColor,
    )
}

/**
 * A glass slider: a bead in the rail's own color that thins into a lens over
 * it while it's held, bending the rail under it. It presses as every glass
 * piece does, and lets go back into a bead.
 *
 * Drag it from anywhere on the rail, or tap where it should go: it stretches
 * over there, front edge first. With [steps], it hops from step to step the
 * same way under the finger, with a tick for each. Arrow keys move it too.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass]; a vertical drag
 * that starts on it still scrolls the list it's in.
 *
 * @param steps how many stops there are between the two ends; 0 is continuous.
 * @param onValueChangeFinished called when a drag, tap or key press is done.
 */
@Composable
fun GlassScope.GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: GlassSliderColors = GlassSliderDefaults.colors(),
    thumbAppearance: GlassAppearance = GlassSliderDefaults.ThumbAppearance,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val math = remember(valueRange, steps) { SliderMath(valueRange, steps) }
    SliderCore(
        fractions = floatArrayOf(math.fractionOf(value)),
        onChange = { _, fraction -> onValueChange(math.valueAt(fraction)) },
        onFinished = onValueChangeFinished,
        math = math,
        enabled = enabled,
        colors = colors,
        thumbAppearance = thumbAppearance,
        interactionSources = remember(interactionSource) { listOf(interactionSource) },
        modifier = modifier,
        descriptions = listOf(null),
    )
}

/**
 * [GlassSlider] with a thumb at each end of a range. The thumbs stop at each
 * other. Each is its own slider to accessibility services, so give them a
 * [startDescription] and [endDescription], such as "Lowest price".
 */
@Composable
fun GlassScope.GlassRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    startDescription: String? = null,
    endDescription: String? = null,
    colors: GlassSliderColors = GlassSliderDefaults.colors(),
    thumbAppearance: GlassAppearance = GlassSliderDefaults.ThumbAppearance,
    startInteractionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    endInteractionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val math = remember(valueRange, steps) { SliderMath(valueRange, steps) }
    val currentValue by rememberUpdatedState(value)
    SliderCore(
        fractions = floatArrayOf(math.fractionOf(value.start), math.fractionOf(value.endInclusive)),
        onChange = { thumb, fraction ->
            val moved = math.valueAt(fraction)
            onValueChange(
                if (thumb == 0) {
                    moved.coerceAtMost(currentValue.endInclusive)..currentValue.endInclusive
                } else {
                    currentValue.start..moved.coerceAtLeast(currentValue.start)
                },
            )
        },
        onFinished = onValueChangeFinished,
        math = math,
        enabled = enabled,
        colors = colors,
        thumbAppearance = thumbAppearance,
        interactionSources = remember(startInteractionSource, endInteractionSource) {
            listOf(startInteractionSource, endInteractionSource)
        },
        modifier = modifier,
        descriptions = listOf(startDescription, endDescription),
    )
}

/** One thumb or two on a rail. [fractions] are where they are, 0 to 1 from the start. */
@Composable
private fun GlassScope.SliderCore(
    fractions: FloatArray,
    onChange: (thumb: Int, fraction: Float) -> Unit,
    onFinished: (() -> Unit)?,
    math: SliderMath,
    enabled: Boolean,
    colors: GlassSliderColors,
    thumbAppearance: GlassAppearance,
    interactionSources: List<MutableInteractionSource>,
    modifier: Modifier,
    descriptions: List<String?>,
) {
    val d = GlassSliderDefaults
    val count = fractions.size
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentFractions by rememberUpdatedState(fractions)
    val currentOnChange by rememberUpdatedState(onChange)
    val currentOnFinished by rememberUpdatedState(onFinished)

    val thumbs = remember(count) { List(count) { ThumbMotion(fractions[it]) } }
    val presses = List(count) { rememberPressMotion(interactionSources[it]) }
    // The thumb a finger is moving freely; its edges follow the finger, not the springs.
    var dragged by remember { mutableIntStateOf(-1) }
    // Bumped when a gesture ends, to go home if the caller didn't take the value.
    var settle by remember { mutableIntStateOf(0) }
    thumbs.forEachIndexed { i, thumb ->
        LaunchedEffect(fractions[i], settle, dragged == i) {
            if (dragged != i) thumb.edges.travelTo(fractions[i], d.LeadingSpec, d.TrailingSpec)
        }
    }

    fun limit(thumb: Int, fraction: Float): Float {
        val low = if (thumb == 1) currentFractions[0] else 0f
        val high = if (thumb == 0 && count == 2) currentFractions[1] else 1f
        return fraction.coerceIn(low, high)
    }

    /** Asks for [fraction]; true if it's somewhere new. */
    fun moveTo(thumb: Int, fraction: Float): Boolean {
        val target = limit(thumb, math.snap(fraction))
        // A stop's own value doesn't always come back as exactly its fraction.
        val same = if (math.steps == 0) 0f else 0.0001f
        if (abs(target - currentFractions[thumb]) <= same) return false
        currentOnChange(thumb, target)
        return true
    }

    val gestures = if (!enabled) Modifier else Modifier.pointerInput(math, rtl, count) {
        val half = d.ThumbWidth.toPx() / 2f
        fun travel() = (size.width - 2 * half).coerceAtLeast(1f)
        fun fractionAt(x: Float) = ((if (rtl) size.width - x else x) - half) / travel()
        awaitEachGesture {
            val down = awaitFirstDown()
            val at = fractionAt(down.position.x)
            var thumb = SliderMath.nearest(at, currentFractions)
            val onThumb = abs(at - currentFractions[thumb]) * travel() <= half
            val pressed = PressInteraction.Press(down.position)
            var pressedOn = -1
            fun press(i: Int) {
                pressedOn = i
                interactionSources[i].tryEmit(pressed)
            }
            // Not until it's sure to be for this when it's off the thumb:
            // it could be the start of a scroll.
            if (onThumb) press(thumb)
            var overSlop = 0f
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                change.consume()
                overSlop = over
            }
            if (drag == null) {
                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                val tapped = up != null && !up.pressed && !up.isConsumed
                if (tapped) {
                    up.consume()
                    if (!onThumb) {
                        press(thumb)
                        if (moveTo(thumb, at)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        currentOnFinished?.invoke()
                    }
                }
                if (pressedOn >= 0) {
                    interactionSources[pressedOn].tryEmit(
                        if (tapped) PressInteraction.Release(pressed) else PressInteraction.Cancel(pressed),
                    )
                }
                return@awaitEachGesture
            }
            val forward = (if (rtl) -overSlop else overSlop) > 0f
            // Two thumbs on one spot: the one that can go that way.
            if (count == 2 && currentFractions[0] == currentFractions[1]) {
                val able = if (forward) 1 else 0
                if (able != thumb) {
                    if (pressedOn >= 0) interactionSources[pressedOn].tryEmit(PressInteraction.Cancel(pressed))
                    pressedOn = -1
                    thumb = able
                }
            }
            if (pressedOn < 0) press(thumb)
            // From where the finger is, or from the thumb, if it's what was grabbed.
            var raw = if (onThumb) currentFractions[thumb] else fractionAt(drag.position.x)
            val motion = thumbs[thumb]
            val free = math.steps == 0
            fun follow() {
                val moved = moveTo(thumb, raw)
                if (free) {
                    val target = limit(thumb, raw.coerceIn(0f, 1f))
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { motion.edges.snapTo(target) }
                    if (moved && (target == 0f || target == 1f)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                } else if (moved) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
            if (free) {
                dragged = thumb
                if (!onThumb) {
                    // Catches up with the finger instead of jumping to it.
                    val behind = motion.edges.center - limit(thumb, raw.coerceIn(0f, 1f))
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        motion.lag.snapTo(behind)
                        motion.lag.animateTo(0f, d.LeadingSpec)
                    }
                }
            }
            if (onThumb) raw += (if (rtl) -overSlop else overSlop) / travel()
            follow()
            var last = drag.position.x
            val finished = horizontalDrag(drag.id) { change ->
                val dx = change.position.x - last
                last = change.position.x
                raw += (if (rtl) -dx else dx) / travel()
                follow()
                change.consume()
            }
            dragged = -1
            settle++
            interactionSources[pressedOn].tryEmit(
                if (finished) PressInteraction.Release(pressed) else PressInteraction.Cancel(pressed),
            )
            currentOnFinished?.invoke()
        }
    }

    fun semantics(i: Int) = Modifier
        .semantics {
            descriptions[i]?.let { contentDescription = it }
            progressBarRangeInfo = ProgressBarRangeInfo(math.valueAt(fractions[i]), math.range, math.steps)
            if (!enabled) disabled()
            setProgress { target ->
                val moved = enabled && moveTo(i, math.fractionOf(target))
                if (moved) currentOnFinished?.invoke()
                moved
            }
        }
        .onKeyEvent { event ->
            val direction = when (event.key) {
                Key.DirectionRight -> if (rtl) -1 else 1
                Key.DirectionLeft -> if (rtl) 1 else -1
                Key.PageUp -> 10
                Key.PageDown -> -10
                else -> 0
            }
            val home = event.key == Key.MoveHome
            val end = event.key == Key.MoveEnd
            if (!enabled || (direction == 0 && !home && !end)) return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) {
                moveTo(i, if (home) 0f else if (end) 1f else currentFractions[i] + direction * math.keyStep)
            } else if (event.type == KeyEventType.KeyUp) {
                currentOnFinished?.invoke()
            }
            true
        }
        .focusable(enabled, interactionSources[i])

    val active = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val inactive = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    val thumbColor = if (enabled) colors.thumbColor else colors.disabledThumbColor
    // Where each thumb was last placed, from the left. The same springs that move them redraw them.
    val placed = remember(count) { FloatArray(count) }
    val railWidth = remember { FloatArray(1) }

    Layout(
        modifier = modifier
            .then(gestures)
            .then(if (count == 1) semantics(0) else Modifier)
            .drawBehind {
                val half = d.ThumbWidth.toPx() / 2f
                val travel = size.width - 2 * half
                val from = if (count == 2) half + thumbs[0].center * travel else 0f
                val to = half + thumbs.last().center * travel
                drawRail(from, to, rtl, active, inactive)
                if (math.steps > 0) {
                    math.ticks.forEach { tick ->
                        val x = half + tick * travel
                        drawCircle(
                            color = when {
                                !enabled -> thumbColor
                                x in from..to -> colors.activeTickColor
                                else -> colors.inactiveTickColor
                            },
                            radius = d.TickSize.toPx() / 2f,
                            center = Offset(if (rtl) size.width - x else x, center.y),
                        )
                    }
                }
                thumbs.forEachIndexed { i, thumb ->
                    val left = thumb.start * travel
                    val width = (thumb.end * travel + 2 * half - left).coerceAtLeast(0f)
                    drawThumbShadow(
                        left = if (rtl) size.width - left - width else left,
                        width = width,
                        scale = presses[i].scale,
                        alpha = thumbColor.alpha * (1f - presses[i].press.value.coerceIn(0f, 1f)),
                    )
                }
            },
        content = {
            thumbs.forEachIndexed { i, thumb ->
                val press = presses[i]
                // Not a child of the thing it's in for accessibility: it is the thing.
                Box(if (count == 1) Modifier else semantics(i)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .glass(appearance = thumbAppearance) {
                                corners = GlassCorners(press.corner(d.ThumbHeight / 2, d.ThumbHeight))
                                scale = press.scale
                                tint = thumbColor.fade(lerp(d.ThumbAlpha, d.HeldThumbAlpha, press.press.value.coerceIn(0f, 1f)))
                                // The rail, for inline glass: it changes color under the thumb's middle.
                                val rail = d.TrackHeight.toPx()
                                val startSide = if (i == 0 && count == 2) inactive else active
                                val endSide = if (i == 0 && count == 2) active else inactive
                                behind(
                                    bar = Rect(
                                        Offset(-placed[i], (size.height - rail) / 2f),
                                        Size(railWidth[0], rail),
                                    ),
                                    left = if (rtl) endSide else startSide,
                                    right = if (rtl) startSide else endSide,
                                    split = size.width / 2f,
                                )
                            },
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(constraints.minWidth, 200.dp.roundToPx())
        val height = d.Height.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
        val side = d.ThumbWidth.toPx()
        val travel = width - side
        val thumbHeight = d.ThumbHeight.roundToPx()
        railWidth[0] = width.toFloat()
        layout(width, height) {
            measurables.forEachIndexed { i, measurable ->
                val left = (thumbs[i].start * travel).roundToInt()
                val right = (thumbs[i].end * travel + side).roundToInt()
                val placeable = measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), thumbHeight))
                placed[i] = (if (rtl) width - right else left).toFloat()
                placeable.placeRelative(left, (height - thumbHeight) / 2)
            }
        }
    }
}

/** A round-ended rail, [active] between [from] and [to] (from the start edge). */
private fun DrawScope.drawRail(from: Float, to: Float, rtl: Boolean, active: Color, inactive: Color) {
    val height = GlassSliderDefaults.TrackHeight.toPx()
    val top = (size.height - height) / 2f
    val radius = CornerRadius(height / 2f)
    val left = if (rtl) size.width - to else from
    val right = if (rtl) size.width - from else to
    val rail = Size(size.width, height)
    // Three clips of one rail rather than two overlapping ones: the colors can be translucent.
    clipRect(right = left) { drawRoundRect(inactive, Offset(0f, top), rail, radius) }
    clipRect(left = right) { drawRoundRect(inactive, Offset(0f, top), rail, radius) }
    clipRect(left = left, right = right) { drawRoundRect(active, Offset(0f, top), rail, radius) }
}

/** A soft edge around a thumb, a little lower than it: rings that add up towards it. */
private fun DrawScope.drawThumbShadow(left: Float, width: Float, scale: Float, alpha: Float) {
    if (alpha <= 0f) return
    val rings = 5
    val spread = GlassSliderDefaults.ThumbShadowSize.toPx()
    val height = GlassSliderDefaults.ThumbHeight.toPx()
    val color = Color.Black.copy(alpha = GlassSliderDefaults.ThumbShadowAlpha * alpha / rings)
    for (ring in 1..rings) {
        val out = spread * ring / rings
        val w = width * scale + 2 * out
        val h = height * scale + 2 * out
        drawRoundRect(
            color = color,
            topLeft = Offset(left + (width - w) / 2f, (size.height - h) / 2f + spread / 4f),
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f),
        )
    }
}

/** Where a thumb is: its two edges, and how far it still is behind the finger. */
private class ThumbMotion(fraction: Float) {
    val edges = TravelEdges(fraction)
    val lag = Animatable(0f)

    val start: Float get() = edges.start.value + lag.value
    val end: Float get() = edges.end.value + lag.value
    val center: Float get() = edges.center + lag.value
}

/**
 * Between a slider's values and where they are on its rail, as a fraction of
 * its length. With [steps] stops between the ends, only those are allowed.
 */
internal class SliderMath(val range: ClosedFloatingPointRange<Float>, val steps: Int) {
    init {
        require(steps >= 0) { "steps can't be negative" }
    }

    private val length = range.endInclusive - range.start

    /** The stops, both ends included; none if it's continuous. */
    val ticks: FloatArray = if (steps == 0) FloatArray(0) else FloatArray(steps + 2) { it / (steps + 1f) }

    /** How far an arrow key goes: one stop, or a hundredth. */
    val keyStep: Float = if (steps == 0) 0.01f else 1f / (steps + 1)

    fun fractionOf(value: Float): Float = if (length <= 0f) 0f else ((value - range.start) / length).coerceIn(0f, 1f)

    fun valueAt(fraction: Float): Float = when {
        fraction <= 0f -> range.start
        // Exactly: start + length isn't always the end in floats.
        fraction >= 1f -> range.endInclusive
        else -> range.start + fraction * length
    }

    /** The nearest place a thumb can be. */
    fun snap(fraction: Float): Float {
        val inside = fraction.coerceIn(0f, 1f)
        return if (steps == 0) inside else (inside * (steps + 1)).roundToInt() / (steps + 1f)
    }

    companion object {
        /** The thumb nearest [fraction]; between two on one spot, the one on that side of them. */
        fun nearest(fraction: Float, thumbs: FloatArray): Int {
            if (thumbs.size < 2) return 0
            val toStart = abs(fraction - thumbs[0])
            val toEnd = abs(fraction - thumbs[1])
            return if (toStart == toEnd) (if (fraction > thumbs[1]) 1 else 0) else if (toStart < toEnd) 0 else 1
        }
    }
}
