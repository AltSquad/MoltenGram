package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// What the single-piece controls (switch, checkbox, chip, button...) share.

/** M3's disabled look, for glass: a faint on-surface tint and faded content. */
internal const val DisabledContainerAlpha = 0.12f
internal const val DisabledContentAlpha = 0.38f

internal fun Color.fade(alpha: Float) = copy(alpha = this.alpha * alpha)

/**
 * A press on a piece with nobody to take room from: [PressShape], drawn
 * rather than laid out. Everything here is animation state, so read it while
 * drawing (in [dev.supergooey.materialglass.glass.GlassScope.glass]'s block).
 */
@Stable
internal class PressMotion(
    val press: Animatable<Float, AnimationVector1D>,
    private val squishState: State<Float>,
) {
    val squish: Float get() = squishState.value

    val scale: Float get() = PressShape.scale(press.value)

    /**
     * The corner to give glass [height] tall that's also scaled by [scale].
     * Scaling a shape scales its radii, so that's undone here to land on
     * exactly the pressed corner.
     */
    fun corner(rest: Dp, height: Dp): Dp = lerp(rest, PressShape.corner(height), squish) / scale
}

/** The two springs of a press, driven by [interactionSource]'s presses and drags. */
@Composable
internal fun rememberPressMotion(
    interactionSource: MutableInteractionSource,
    pressSpec: AnimationSpec<Float> = GlassMotion.pressSpec(),
    squishSpec: FiniteAnimationSpec<Float> = GlassMotion.squishSpec(),
): PressMotion {
    val press = remember { Animatable(0f) }
    PressSpring(interactionSource, press, pressSpec)
    val pressed by interactionSource.collectIsPressedAsState()
    val dragged by interactionSource.collectIsDraggedAsState()
    val squish = animateFloatAsState(if (pressed || dragged) 1f else 0f, squishSpec, label = "squish")
    return remember(press, squish) { PressMotion(press, squish) }
}

/** [rememberPressMotion] for a piece that's told when it's [held], by a sweep. */
@Composable
internal fun rememberHeldMotion(
    held: Boolean,
    pressSpec: AnimationSpec<Float> = GlassMotion.pressSpec(),
    squishSpec: FiniteAnimationSpec<Float> = GlassMotion.squishSpec(),
): PressMotion {
    val press = remember { Animatable(0f) }
    val everHeld = remember { BooleanArray(1) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(held) {
        if (held) {
            everHeld[0] = true
            // Outlives a quick release, which waits for it below.
            scope.launch { press.animateTo(1f, pressSpec) }
        } else if (everHeld[0]) {
            snapshotFlow { press.value }.first { it > GlassMotion.PressReleaseThreshold }
            press.animateTo(0f, pressSpec)
        }
    }
    val squish = animateFloatAsState(if (held) 1f else 0f, squishSpec, label = "squish")
    return remember(press, squish) { PressMotion(press, squish) }
}

/** Where [t] is after [from], as a fraction of the rest: [GlassMotion.phase], but it keeps an overshoot past 1. */
internal fun unroll(t: Float, from: Float): Float = ((t - from) / (1f - from)).coerceAtLeast(0f)

/**
 * The two edges of something that slides between places (a thumb, a
 * selection pill): whichever edge leads is on a stiffer spring than the one
 * that trails, so it stretches on the way and settles back to its size.
 * What the numbers mean is the caller's: a fraction of a track, or an index.
 */
@Stable
internal class TravelEdges(start: Float, end: Float = start) {
    val start = Animatable(start)
    val end = Animatable(end)

    val center: Float get() = (start.value + end.value) / 2f

    suspend fun travelTo(
        target: Float,
        leading: AnimationSpec<Float>,
        trailing: AnimationSpec<Float>,
    ) = coroutineScope {
        // Decided once: the center overshoots on the way.
        val forward = target > center
        launch { start.animateTo(target, if (forward) trailing else leading) }
        launch { end.animateTo(target, if (forward) leading else trailing) }
        Unit
    }

    /** Both edges to [position] at once: under a finger there's no lag. */
    suspend fun snapTo(position: Float) = coroutineScope {
        launch(start = CoroutineStart.UNDISPATCHED) { start.snapTo(position) }
        launch(start = CoroutineStart.UNDISPATCHED) { end.snapTo(position) }
        Unit
    }
}

/**
 * Follows a finger across siblings, as the toolbar does: it watches on the
 * way in without consuming, so a plain tap stays the item's own click. Once
 * the finger has crossed from the item it started on into another, it takes
 * the rest of the gesture, which cancels that click.
 *
 * @param itemAt the item under a position, given the current one (to stay on
 * in a gap or off the ends), or -1.
 * @param onEnter the finger crossed into another item.
 * @param onUp the gesture ended: let go on item `sweptTo` after crossing into
 * it, or -1 if it never crossed or was taken away.
 */
internal suspend fun PointerInputScope.detectSweep(
    itemAt: (position: Offset, current: Int) -> Int,
    onEnter: (index: Int) -> Unit,
    onDown: (index: Int) -> Unit = {},
    onUp: (sweptTo: Int) -> Unit = {},
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var current = itemAt(down.position, -1)
        if (current < 0) return@awaitEachGesture
        onDown(current)
        var sweeping = false
        var released = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    released = true
                    if (sweeping) change.consume()
                    break
                }
                val hit = itemAt(change.position, current)
                if (hit >= 0 && hit != current) {
                    sweeping = true
                    current = hit
                    onEnter(hit)
                }
                if (sweeping) {
                    change.consume()
                } else {
                    // Once everyone else has seen it: a move that's taken
                    // means something around this started scrolling.
                    val after = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id }
                    if (after != null && after.pressed && after.isConsumed) break
                }
            }
        } finally {
            onUp(if (released && sweeping) current else -1)
        }
    }
}
