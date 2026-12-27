package dev.supergooey.materialglass.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.inlineGlass
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.round

/**
 * The track colors tint its glass; the thumb is a bead of [thumbColor], or
 * [checkedThumbColor] once it's on, and whatever's on it is in
 * [thumbContentColor] (or the checked one).
 */
@Immutable
data class GlassSwitchColors(
    val trackColor: Color,
    val checkedTrackColor: Color,
    val thumbColor: Color,
    val checkedThumbColor: Color,
    val thumbContentColor: Color,
    val checkedThumbContentColor: Color,
    val disabledTrackColor: Color,
    val disabledCheckedTrackColor: Color,
    val disabledThumbColor: Color,
)

object GlassSwitchDefaults {
    // M3's switch metrics, with its checked thumb in both states: glass
    // shows its state with its tint, not its size.
    val TrackWidth = 52.dp
    val TrackHeight = 32.dp
    val ThumbSize = 24.dp
    val ThumbPadding = 4.dp

    const val TintAlpha = 0.75f

    /** The bead's tint at rest: nearly solid, so it reads as the thing to move. */
    const val ThumbAlpha = 0.96f

    /** Its tint half way across or while held: the track shows through, the bead keeps its color. */
    const val MovingThumbAlpha = 0.72f

    /** The split button's softer glass, sized for the track. */
    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(TrackHeight)

    /** Sized for the bead. Bends less: there's only the track to bend. */
    val ThumbAppearance: GlassAppearance = Appearance.copy(strength = 40f, aberration = 5f)

    /** The bead's front edge, on the way over. */
    val LeadingSpec: AnimationSpec<Float> = GlassMotion.SelectionLeading.spec()

    /** Its back edge, catching up. */
    val TrailingSpec: AnimationSpec<Float> = GlassMotion.SelectionTrailing.spec()

    /** primaryContainer off, deepening to primary on, with a bead in the other of the two. */
    @Composable
    fun colors(
        trackColor: Color = MaterialTheme.colorScheme.primaryContainer,
        checkedTrackColor: Color = MaterialTheme.colorScheme.primary,
        thumbColor: Color = checkedTrackColor,
        checkedThumbColor: Color = trackColor,
        thumbContentColor: Color = MaterialTheme.colorScheme.onPrimary,
        checkedThumbContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        disabledTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledCheckedTrackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
        disabledThumbColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
    ) = GlassSwitchColors(
        trackColor = trackColor,
        checkedTrackColor = checkedTrackColor,
        thumbColor = thumbColor,
        checkedThumbColor = checkedThumbColor,
        thumbContentColor = thumbContentColor,
        checkedThumbContentColor = checkedThumbContentColor,
        disabledTrackColor = disabledTrackColor,
        disabledCheckedTrackColor = disabledCheckedTrackColor,
        disabledThumbColor = disabledThumbColor,
    )
}

/**
 * A glass switch: a tinted glass track with a bead of the opposite tint in it.
 *
 * Toggled, the bead's front edge sets off on a stiffer spring than its back
 * edge, so it stretches across the track and pulls itself together on the
 * other side. On the way it thins, showing some of the track through
 * it, and both tints change over with its position. At rest it's a crisp disc.
 *
 * Tap it, or drag the bead: it follows the finger and goes to whichever end
 * is nearer when let go. Pressed, it squishes and grows as every piece does.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass] for a row in a list.
 *
 * @param onCheckedChange null to only show the state, when the whole row it
 * sits in is what's toggled.
 * @param thumbContent an optional icon on the bead, 16dp or smaller.
 */
@Composable
fun GlassScope.GlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: GlassSwitchColors = GlassSwitchDefaults.colors(),
    appearance: GlassAppearance = GlassSwitchDefaults.Appearance,
    tintAlpha: Float = GlassSwitchDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    thumbContent: (@Composable () -> Unit)? = null,
) {
    val d = GlassSwitchDefaults
    val press = rememberPressMotion(interactionSource)
    // 0 = off, 1 = on, for each edge of the bead on its own.
    val edges = remember { TravelEdges(if (checked) 1f else 0f) }
    // Bumped when a drag ends, to go home even if the caller kept the state.
    var settle by remember { mutableIntStateOf(0) }
    LaunchedEffect(checked, settle) {
        edges.travelTo(if (checked) 1f else 0f, d.LeadingSpec, d.TrailingSpec)
    }

    val haptics = LocalHapticFeedback.current
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)
    fun change(to: Boolean) {
        haptics.performHapticFeedback(if (to) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        currentOnChange?.invoke(to)
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val travelPx = with(LocalDensity.current) { (d.TrackWidth - d.ThumbPadding * 2 - d.ThumbSize).toPx() }
    val input = if (onCheckedChange == null) {
        Modifier
    } else {
        Modifier
            .minimumInteractiveComponentSize()
            // No ripple: the bead's press is the indication.
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = ::change,
            )
            .draggable(
                state = rememberDraggableState { delta ->
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        edges.snapTo((edges.center + delta / travelPx).coerceIn(0f, 1f))
                    }
                },
                orientation = Orientation.Horizontal,
                enabled = enabled,
                interactionSource = interactionSource,
                reverseDirection = rtl,
                onDragStopped = {
                    val to = edges.center > 0.5f
                    if (to != currentChecked) change(to)
                    settle++
                },
            )
    }

    val off = if (enabled) colors.trackColor.fade(tintAlpha) else colors.disabledTrackColor
    val on = if (enabled) colors.checkedTrackColor.fade(tintAlpha) else colors.disabledCheckedTrackColor
    val thumbOff = if (enabled) colors.thumbColor else colors.disabledThumbColor
    val thumbOn = if (enabled) colors.checkedThumbColor else colors.disabledThumbColor
    fun trackTint() = lerp(off, on, edges.center.coerceIn(0f, 1f))
    // Where the bead was last placed, from the track's top left. Plain
    // state: the same springs that move it redraw it.
    val placed = remember { FloatArray(2) }
    val thumbAppearance = remember(appearance) {
        val base = d.Appearance
        val bevelScale = if (base.bevelWidth.value > 0f) appearance.bevelWidth.value / base.bevelWidth.value else 1f
        val extrusionScale = if (base.extrusion.value > 0f) appearance.extrusion.value / base.extrusion.value else 1f
        val strengthScale = if (base.strength > 0f) appearance.strength / base.strength else 1f
        val aberrationScale = if (base.aberration > 0f) appearance.aberration / base.aberration else 1f
        d.ThumbAppearance.copy(
            bevelWidth = d.ThumbAppearance.bevelWidth * bevelScale,
            extrusion = d.ThumbAppearance.extrusion * extrusionScale,
            strength = d.ThumbAppearance.strength * strengthScale,
            aberration = d.ThumbAppearance.aberration * aberrationScale,
            blurRadius = appearance.blurRadius,
            rimStrength = appearance.rimStrength,
            rimFloor = appearance.rimFloor,
            shadeStrength = appearance.shadeStrength,
        )
    }

    Box(
        modifier = modifier
            .then(input)
            .requiredSize(d.TrackWidth, d.TrackHeight)
            .glass(appearance = appearance) {
                corners = GlassCorners(d.TrackHeight / 2)
                tint = trackTint()
            },
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val side = d.ThumbSize.toPx()
                    val padding = d.ThumbPadding.toPx()
                    val travel = constraints.maxWidth - 2 * padding - side
                    // Rounds edges, not the width, so the still edge never wobbles.
                    val left = round(padding + edges.start.value * travel).toInt()
                    val right = round(padding + side + edges.end.value * travel).toInt()
                    val height = round(side).toInt()
                    val placeable = measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), height))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val top = (constraints.maxHeight - height) / 2
                        placed[0] = (if (rtl) constraints.maxWidth - right else left).toFloat()
                        placed[1] = top.toFloat()
                        placeable.placeRelative(left, top)
                    }
                }
                .inlineGlass(thumbAppearance) {
                    val clear = maxOf(GlassMotion.bell(edges.center), press.press.value.coerceIn(0f, 1f))
                    corners = GlassCorners(press.corner(d.ThumbSize / 2, d.ThumbSize))
                    scale = press.scale
                    tint = lerp(thumbOff, thumbOn, edges.center.coerceIn(0f, 1f)).fade(lerp(d.ThumbAlpha, d.MovingThumbAlpha, clear))
                    behind(
                        bar = Rect(
                            Offset(-placed[0], -placed[1]),
                            Size(d.TrackWidth.toPx(), d.TrackHeight.toPx()),
                        ),
                        left = trackTint(),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (thumbContent != null) {
                CompositionLocalProvider(
                    LocalContentColor provides if (checked) colors.checkedThumbContentColor else colors.thumbContentColor,
                ) {
                    Box(
                        Modifier.graphicsLayer {
                            // Gone on the way over: nothing sits on goo.
                            alpha = 1f - GlassMotion.bell(edges.center)
                            scaleX = press.scale
                            scaleY = press.scale
                        },
                    ) { thumbContent() }
                }
            }
        }
    }
}
