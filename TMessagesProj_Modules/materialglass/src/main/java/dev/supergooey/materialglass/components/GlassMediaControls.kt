package dev.supergooey.materialglass.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassGroup
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.motion.GlassMotion
import kotlin.math.roundToInt

object GlassMediaControlsDefaults {
    // Fixed size, 272dp wide in all: 64 + 8 + 128 + 8 + 64.
    val Height = 96.dp
    val SideWidth = 64.dp
    val PlayWidth = 128.dp
    val Spacing = 8.dp

    // Play button: a pill while paused, a rounded rect while playing.
    val PausedCorner = Height / 2
    val PlayingCorner = 24.dp

    // Side buttons: tall pills at rest.
    val SideCorner = Height / 2

    val SideIconSize = 32.dp
    val PlayIconSize = 40.dp

    /**
     * Drives a pressed button's neighbors. Softer than the pressed button's
     * own spring, so they lag it: the growing button squeezes the gap (and
     * blobs into them) before they're shoved clear. Bouncy, so they overshoot
     * a little when shoved, and again when they come back on release.
     */
    val ShoveStiffness = GlassMotion.Shove.stiffness
    val ShoveDamping = GlassMotion.Shove.dampingRatio

    /**
     * How far the group reaches to blob while the side buttons travel, at the
     * midpoint of the trip. Like the toolbar's FAB, they bridge to the play
     * button on the way in and pinch off on the way out.
     */
    val TravelMergeRadius = GlassMotion.TravelMergeRadius

    /**
     * The fraction of the collapse spent sliding before the side buttons
     * start shrinking, so they're still full-size when they blob into the
     * play button. Same as the toolbar's FAB.
     */
    const val ShrinkDelay = GlassMotion.ShrinkDelay

    /**
     * The fraction of the collapse over which the side icons fade out: gone
     * before the containers start blobbing into the play button. Expanding,
     * they fade in only once the containers have pinched off.
     */
    const val IconFadeEnd = GlassMotion.ContentFadeEnd

    /** How strongly the container colors tint the glass, as in the floating toolbar. */
    const val TintAlpha = 0.75f

    /** The GlassScope default, its bevel and extrusion sized for the buttons' [Height]: 20dp and 6dp, as tuned. */
    val Appearance = GlassAppearance().sizedFor(Height)


    /**
     * The FAB menu's primary set: primaryContainer side buttons, and a play
     * button that's primaryContainer while paused and deepens to primary
     * while playing, like the FAB turning into the close button.
     */
    @Composable
    fun colors(
        sideContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        sideContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        pausedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        pausedContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        playingContainerColor: Color = MaterialTheme.colorScheme.primary,
        playingContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    ) = GlassMediaControlsColors(
        sideContainerColor,
        sideContentColor,
        pausedContainerColor,
        pausedContentColor,
        playingContainerColor,
        playingContentColor,
    )
}

/** Container colors tint the glass; content colors go to the icons on top. */
@Immutable
data class GlassMediaControlsColors(
    val sideContainerColor: Color,
    val sideContentColor: Color,
    val pausedContainerColor: Color,
    val pausedContentColor: Color,
    val playingContainerColor: Color,
    val playingContentColor: Color,
)

/**
 * Glass media controls: a large play/pause button between replay-10 (or custom
 * [replayIcon]) and forward-10 (or custom [forwardIcon]), all in one
 * [GlassGroup] so they blob together.
 *
 * When [alwaysShowSides] is `false` (default), only the play button shows
 * while paused: a clear glass pill with the side buttons tucked behind it.
 * Playing tints it and shoots the side buttons out; pausing slides them back
 * in, where they blob into the play button and shrink away. When
 * [alwaysShowSides] is `true`, both side buttons stay expanded and interactive
 * even while paused.
 *
 * Presses trade space between the buttons. Every pressed button presses as
 * [PressShape] says: into the small-cornered rect for its height, scaled up
 * uniformly. Neighbors only get narrower and pushed. The pressed button grows ahead of its
 * neighbors giving way, so it squeezes the gap, then shoves them clear: held,
 * the gaps are back to [GlassMediaControlsDefaults.Spacing]. Presses never
 * merge the buttons; only traveling does.
 * - A pressed side button takes its room from the play button.
 * - A pressed play button squeezes both side buttons (or, with them tucked
 *   away, just grows).
 */
@Composable
fun GlassScope.GlassMediaControls(
    playing: Boolean,
    onPlayingChange: (Boolean) -> Unit,
    onReplay: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
    colors: GlassMediaControlsColors = GlassMediaControlsDefaults.colors(),
    appearance: GlassAppearance = GlassMediaControlsDefaults.Appearance,
    travelMergeRadius: Dp = GlassMediaControlsDefaults.TravelMergeRadius,
    tintAlpha: Float = GlassMediaControlsDefaults.TintAlpha,
    expansionStiffness: Float = Spring.StiffnessVeryLow,
    replayIcon: ImageVector = MediaControlIcons.Replay10,
    forwardIcon: ImageVector = MediaControlIcons.Forward10,
    replayContentDescription: String = "Replay 10 seconds",
    forwardContentDescription: String = "Forward 10 seconds",
    alwaysShowSides: Boolean = false,
    scale: Float = 1f,
) {
    val safeScale = scale.coerceIn(0.6f, 1.4f)
    val scaledHeight = GlassMediaControlsDefaults.Height * safeScale
    val scaledSideWidth = GlassMediaControlsDefaults.SideWidth * safeScale
    val scaledPlayWidth = GlassMediaControlsDefaults.PlayWidth * safeScale
    val scaledSpacing = GlassMediaControlsDefaults.Spacing * safeScale
    val scaledSideIconSize = GlassMediaControlsDefaults.SideIconSize * safeScale
    val scaledPlayIconSize = GlassMediaControlsDefaults.PlayIconSize * safeScale
    val scaledPausedCorner = scaledHeight / 2
    val scaledPlayingCorner = GlassMediaControlsDefaults.PlayingCorner * safeScale
    val scaledSideCorner = scaledHeight / 2
    val effectiveAppearance = if (appearance == GlassMediaControlsDefaults.Appearance && safeScale != 1f) {
        GlassMediaControlsDefaults.Appearance.sizedFor(scaledHeight)
    } else {
        appearance
    }

    val spatialSpec = GlassMotion.pressSpec<Float>()
    val sidePressGrowth = PressShape.growth(scaledSideWidth)
    val playPressGrowth = PressShape.growth(scaledPlayWidth)
    val pressedCorner = PressShape.corner(scaledHeight)
    val group = remember { GlassGroup(mergeRadius = 0.dp) }
    // 0 = at rest, 1 = fully pressed. Read only during measure, so a press
    // re-lays out the row without recomposing it.
    val replayPress = remember { Animatable(0f) }
    val playPress = remember { Animatable(0f) }
    val forwardPress = remember { Animatable(0f) }
    // The same presses on a softer spring: how far each one has shoved its
    // neighbors so far. The gap a press squeezes is (press - shove) * growth.
    val replayShove = remember { Animatable(0f) }
    val playShove = remember { Animatable(0f) }
    val forwardShove = remember { Animatable(0f) }
    val shoveSpec = spring<Float>(
        dampingRatio = GlassMediaControlsDefaults.ShoveDamping,
        stiffness = GlassMediaControlsDefaults.ShoveStiffness,
    )

    // 0 = side buttons tucked behind play, 1 = out. Out, a bouncy spring
    // shoots them past their spots and they settle back; in, an unbouncy one
    // merges them into the play button smoothly.
    val sidesOut = playing || alwaysShowSides
    val expansion by animateFloatAsState(
        targetValue = if (sidesOut) 1f else 0f,
        animationSpec = GlassMotion.travel(out = sidesOut, stiffness = expansionStiffness).spec(),
    )
    val shrink = if (alwaysShowSides) 0f else GlassMotion.shrink(expansion, GlassMediaControlsDefaults.ShrinkDelay)
    val sideIconAlpha = if (alwaysShowSides) 1f else GlassMotion.contentAlpha(expansion, GlassMediaControlsDefaults.IconFadeEnd)
    // Swells mid-trip only, so the buttons blob while traveling but sit
    // crisp (merging only under a press) once out.
    val travel = GlassMotion.bell(expansion)
    SideEffect { group.mergeRadius = travelMergeRadius * safeScale * travel }

    val sideTint = colors.sideContainerColor.withTint(tintAlpha)
    val effectsSpec = GlassMotion.tintSpec<Color>()
    val playTint by animateColorAsState(
        targetValue = if (playing) {
            colors.playingContainerColor.withTint(tintAlpha)
        } else {
            colors.pausedContainerColor.withTint(tintAlpha)
        },
        animationSpec = effectsSpec,
    )
    val playIconColor by animateColorAsState(
        targetValue = if (playing) colors.playingContentColor else colors.pausedContentColor,
        animationSpec = effectsSpec,
    )

    Layout(
        modifier = modifier,
        content = {
            MediaButton(
                press = replayPress,
                shove = replayShove,
                spatialSpec = spatialSpec,
                shoveSpec = shoveSpec,
                restCorner = scaledSideCorner,
                pressedCorner = pressedCorner,
                enabled = sidesOut,
                scale = 1f - shrink,
                contentAlpha = sideIconAlpha,
                tint = sideTint,
                group = group,
                appearance = effectiveAppearance,
                onClick = onReplay,
            ) {
                MediaIcon(replayIcon, replayContentDescription, scaledSideIconSize, colors.sideContentColor)
            }
            MediaButton(
                press = playPress,
                shove = playShove,
                spatialSpec = spatialSpec,
                shoveSpec = shoveSpec,
                restCorner = if (playing) {
                    scaledPlayingCorner
                } else {
                    scaledPausedCorner
                },
                pressedCorner = pressedCorner,
                tint = playTint,
                group = group,
                appearance = effectiveAppearance,
                onClick = { onPlayingChange(!playing) },
            ) {
                Crossfade(playing, animationSpec = GlassMotion.iconSwapSpec()) { isPlaying ->
                    MediaIcon(
                        icon = if (isPlaying) MediaControlIcons.Pause else MediaControlIcons.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        size = scaledPlayIconSize,
                        tint = playIconColor,
                    )
                }
            }
            MediaButton(
                press = forwardPress,
                shove = forwardShove,
                spatialSpec = spatialSpec,
                shoveSpec = shoveSpec,
                restCorner = scaledSideCorner,
                pressedCorner = pressedCorner,
                enabled = sidesOut,
                scale = 1f - shrink,
                contentAlpha = sideIconAlpha,
                tint = sideTint,
                group = group,
                appearance = effectiveAppearance,
                onClick = onForward,
            ) {
                MediaIcon(forwardIcon, forwardContentDescription, scaledSideIconSize, colors.sideContentColor)
            }
        },
    ) { measurables, constraints ->
        val height = scaledHeight.roundToPx()
        val spacing = scaledSpacing.roundToPx()
        val side = scaledSideWidth.toPx()
        val growth = sidePressGrowth.toPx()
        val playGrowth = playPressGrowth.toPx()

        // Springs can undershoot below 0; only let presses take space. A
        // pressed button grows with its press; its neighbors give up the room
        // with its (lagging) shove. Until the shove catches up, the growth
        // eats into the gaps instead, so the total width never changes.
        val r = replayPress.value.coerceAtLeast(0f)
        val p = playPress.value.coerceAtLeast(0f)
        val f = forwardPress.value.coerceAtLeast(0f)
        // Shoves aren't clamped: their overshoot below 0 on release is the
        // neighbors bouncing back past their resting size.
        val rs = replayShove.value
        val ps = playShove.value
        val fs = forwardShove.value
        val playBase = scaledPlayWidth.toPx()
        val replayWidth = (side + r * growth - ps * playGrowth / 2f).roundToInt()
        val forwardWidth = (side + f * growth - ps * playGrowth / 2f).roundToInt()
        val playWidth = (playBase + p * playGrowth - (rs + fs) * growth)
            .roundToInt().coerceAtLeast(0)
        // Each gap shrinks by however far its neighbors' growth is ahead of
        // their shove. Negative overlaps the shapes, and the merge blobs them.
        val leftGap = spacing - ((r - rs) * growth + (p - ps) * playGrowth / 2f).roundToInt()
        val rightGap = spacing - ((f - fs) * growth + (p - ps) * playGrowth / 2f).roundToInt()

        val widths = intArrayOf(replayWidth, playWidth, forwardWidth)
        // Uniform scaling for the pressed button only: taller by the same
        // factor its own press widens it, about the row's center line. A
        // squeezed neighbor just gets narrower (and pushed), never shorter.
        val ownScale = floatArrayOf(PressShape.scale(r), PressShape.scale(p), PressShape.scale(f))
        val tops = IntArray(3)
        val (replay, play, forward) = measurables.mapIndexed { i, measurable ->
            val h = height * ownScale[i]
            tops[i] = ((height - h) / 2f).roundToInt()
            val bottom = ((height + h) / 2f).roundToInt()
            measurable.measure(
                constraints.copy(
                    minWidth = widths[i],
                    maxWidth = widths[i],
                    minHeight = (bottom - tops[i]).coerceAtLeast(0),
                    maxHeight = (bottom - tops[i]).coerceAtLeast(0),
                )
            )
        }

        // Out (e = 1): replay, gap, play, gap, forward. Tucked (e = 0): each
        // side button just inside the play button's matching edge. The
        // bounce can carry e past 1, flinging them a little further out.
        val e = expansion.coerceAtLeast(0f)
        val playX = (e * (replay.width + leftGap)).roundToInt()
        val forwardX = playX + play.width - forward.width +
            (e * (forward.width + rightGap)).roundToInt()
        val width = maxOf(playX + play.width, forwardX + forward.width)
        layout(width, height) {
            replay.placeRelative(0, tops[0])
            forward.placeRelative(forwardX, tops[2])
            // Placed last so it's on top for touches while the others are
            // tucked behind it.
            play.placeRelative(playX, tops[1])
        }
    }
}

@Composable
private fun GlassScope.MediaButton(
    press: Animatable<Float, *>,
    shove: Animatable<Float, *>,
    spatialSpec: AnimationSpec<Float>,
    shoveSpec: AnimationSpec<Float>,
    restCorner: Dp,
    pressedCorner: Dp,
    tint: Color,
    group: GlassGroup,
    appearance: GlassAppearance,
    onClick: () -> Unit,
    enabled: Boolean = true,
    scale: Float = 1f,
    contentAlpha: Float = 1f,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    PressSpring(interactionSource, press, spatialSpec, shove, shoveSpec)

    // The spring can overshoot below 0; the shader clamps each radius.
    val corner by animateDpAsState(
        targetValue = if (pressed) pressedCorner else restCorner,
        animationSpec = GlassMotion.squishSpec(),
    )

    Box(
        modifier = Modifier
            .glass(
                corners = GlassCorners(corner),
                tint = tint,
                group = group,
                scale = scale,
                appearance = appearance,
            )
            // After .glass, so it fades the content drawn on the glass.
            .graphicsLayer { alpha = contentAlpha }
            // No ripple: the shape morph, resize and blobbing are the indication.
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun MediaIcon(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    tint: Color,
) {
    Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(size), tint = tint)
}

private object MediaControlIcons {
    val PlayArrow: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "MediaControl.PlayArrow",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.Black)) {
            moveTo(8.0f, 5.0f)
            verticalLineToRelative(14.0f)
            lineToRelative(11.0f, -7.0f)
            close()
        }.build()
    }

    val Pause: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "MediaControl.Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.Black)) {
            moveTo(6.0f, 19.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(14.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }.build()
    }

    val Replay10: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "MediaControl.Replay10",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.Black)) {
            moveTo(12.0f, 5.0f)
            verticalLineTo(1.0f)
            lineTo(7.0f, 6.0f)
            lineToRelative(5.0f, 5.0f)
            verticalLineTo(7.0f)
            curveToRelative(3.31f, 0.0f, 6.0f, 2.69f, 6.0f, 6.0f)
            reflectiveCurveToRelative(-2.69f, 6.0f, -6.0f, 6.0f)
            reflectiveCurveToRelative(-6.0f, -2.69f, -6.0f, -6.0f)
            horizontalLineTo(4.0f)
            curveToRelative(0.0f, 4.42f, 3.58f, 8.0f, 8.0f, 8.0f)
            reflectiveCurveToRelative(8.0f, -3.58f, 8.0f, -8.0f)
            curveToRelative(0.0f, -4.42f, -3.58f, -8.0f, -8.0f, -8.0f)
            close()
        }.path(fill = SolidColor(Color.Black)) {
            moveTo(10.89f, 16.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(-3.27f)
            lineToRelative(-1.01f, 0.31f)
            verticalLineToRelative(-0.69f)
            lineToRelative(1.82f, -0.65f)
            horizontalLineToRelative(0.09f)
            verticalLineTo(16.0f)
            close()
        }.path(fill = SolidColor(Color.Black)) {
            moveTo(15.17f, 14.24f)
            curveToRelative(0.0f, 0.32f, -0.03f, 0.6f, -0.1f, 0.82f)
            reflectiveCurveToRelative(-0.17f, 0.42f, -0.29f, 0.57f)
            reflectiveCurveToRelative(-0.28f, 0.26f, -0.45f, 0.33f)
            reflectiveCurveToRelative(-0.37f, 0.1f, -0.59f, 0.1f)
            reflectiveCurveToRelative(-0.41f, -0.03f, -0.59f, -0.1f)
            reflectiveCurveToRelative(-0.33f, -0.18f, -0.46f, -0.33f)
            reflectiveCurveToRelative(-0.23f, -0.34f, -0.3f, -0.57f)
            reflectiveCurveToRelative(-0.11f, -0.5f, -0.11f, -0.82f)
            verticalLineToRelative(-0.74f)
            curveToRelative(0.0f, -0.32f, 0.03f, -0.6f, 0.1f, -0.82f)
            reflectiveCurveToRelative(0.17f, -0.42f, 0.29f, -0.57f)
            reflectiveCurveToRelative(0.28f, -0.26f, 0.45f, -0.33f)
            reflectiveCurveToRelative(0.37f, -0.1f, 0.59f, -0.1f)
            reflectiveCurveToRelative(0.41f, 0.03f, 0.59f, 0.1f)
            reflectiveCurveToRelative(0.33f, 0.18f, 0.46f, 0.33f)
            reflectiveCurveToRelative(0.23f, 0.34f, 0.3f, 0.57f)
            reflectiveCurveToRelative(0.11f, 0.5f, 0.11f, 0.82f)
            verticalLineTo(14.24f)
            close()
            moveTo(14.32f, 13.38f)
            curveToRelative(0.0f, -0.19f, -0.01f, -0.35f, -0.04f, -0.48f)
            reflectiveCurveToRelative(-0.06f, -0.24f, -0.11f, -0.32f)
            reflectiveCurveToRelative(-0.11f, -0.14f, -0.19f, -0.17f)
            reflectiveCurveToRelative(-0.16f, -0.05f, -0.25f, -0.05f)
            reflectiveCurveToRelative(-0.18f, 0.02f, -0.25f, 0.05f)
            reflectiveCurveToRelative(-0.14f, 0.09f, -0.19f, 0.17f)
            reflectiveCurveToRelative(-0.09f, 0.19f, -0.11f, 0.32f)
            reflectiveCurveToRelative(-0.04f, 0.29f, -0.04f, 0.48f)
            verticalLineToRelative(0.97f)
            curveToRelative(0.0f, 0.19f, 0.01f, 0.35f, 0.04f, 0.48f)
            reflectiveCurveToRelative(0.06f, 0.24f, 0.11f, 0.32f)
            reflectiveCurveToRelative(0.11f, 0.14f, 0.19f, 0.17f)
            reflectiveCurveToRelative(0.16f, 0.05f, 0.25f, 0.05f)
            reflectiveCurveToRelative(0.18f, -0.02f, 0.25f, -0.05f)
            reflectiveCurveToRelative(0.14f, -0.09f, 0.19f, -0.17f)
            reflectiveCurveToRelative(0.09f, -0.19f, 0.11f, -0.32f)
            reflectiveCurveToRelative(0.04f, -0.29f, 0.04f, -0.48f)
            verticalLineTo(13.38f)
            close()
        }.build()
    }

    val Forward10: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(
            name = "MediaControl.Forward10",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).path(fill = SolidColor(Color.Black)) {
            moveTo(18.0f, 13.0f)
            curveToRelative(0.0f, 3.31f, -2.69f, 6.0f, -6.0f, 6.0f)
            reflectiveCurveToRelative(-6.0f, -2.69f, -6.0f, -6.0f)
            reflectiveCurveToRelative(2.69f, -6.0f, 6.0f, -6.0f)
            verticalLineToRelative(4.0f)
            lineToRelative(5.0f, -5.0f)
            lineToRelative(-5.0f, -5.0f)
            verticalLineToRelative(4.0f)
            curveToRelative(-4.42f, 0.0f, -8.0f, 3.58f, -8.0f, 8.0f)
            curveToRelative(0.0f, 4.42f, 3.58f, 8.0f, 8.0f, 8.0f)
            reflectiveCurveToRelative(8.0f, -3.58f, 8.0f, -8.0f)
            horizontalLineToRelative(-2.0f)
            close()
        }.path(fill = SolidColor(Color.Black)) {
            moveTo(10.9f, 16.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(-3.27f)
            lineToRelative(-1.01f, 0.31f)
            verticalLineToRelative(-0.69f)
            lineToRelative(1.82f, -0.65f)
            horizontalLineToRelative(0.09f)
            verticalLineTo(16.0f)
            close()
        }.path(fill = SolidColor(Color.Black)) {
            moveTo(15.17f, 14.24f)
            curveToRelative(0.0f, 0.32f, -0.03f, 0.6f, -0.1f, 0.82f)
            reflectiveCurveToRelative(-0.17f, 0.42f, -0.29f, 0.57f)
            reflectiveCurveToRelative(-0.28f, 0.26f, -0.45f, 0.33f)
            reflectiveCurveToRelative(-0.37f, 0.1f, -0.59f, 0.1f)
            reflectiveCurveToRelative(-0.41f, -0.03f, -0.59f, -0.1f)
            reflectiveCurveToRelative(-0.33f, -0.18f, -0.46f, -0.33f)
            reflectiveCurveToRelative(-0.23f, -0.34f, -0.3f, -0.57f)
            reflectiveCurveToRelative(-0.11f, -0.5f, -0.11f, -0.82f)
            verticalLineToRelative(-0.74f)
            curveToRelative(0.0f, -0.32f, 0.03f, -0.6f, 0.1f, -0.82f)
            reflectiveCurveToRelative(0.17f, -0.42f, 0.29f, -0.57f)
            reflectiveCurveToRelative(0.28f, -0.26f, 0.45f, -0.33f)
            reflectiveCurveToRelative(0.37f, -0.1f, 0.59f, -0.1f)
            reflectiveCurveToRelative(0.41f, 0.03f, 0.59f, 0.1f)
            reflectiveCurveToRelative(0.33f, 0.18f, 0.46f, 0.33f)
            reflectiveCurveToRelative(0.23f, 0.34f, 0.3f, 0.57f)
            reflectiveCurveToRelative(0.11f, 0.5f, 0.11f, 0.82f)
            verticalLineTo(14.24f)
            close()
            moveTo(14.32f, 13.38f)
            curveToRelative(0.0f, -0.19f, -0.01f, -0.35f, -0.04f, -0.48f)
            reflectiveCurveToRelative(-0.06f, -0.24f, -0.11f, -0.32f)
            reflectiveCurveToRelative(-0.11f, -0.14f, -0.19f, -0.17f)
            reflectiveCurveToRelative(-0.16f, -0.05f, -0.25f, -0.05f)
            reflectiveCurveToRelative(-0.18f, 0.02f, -0.25f, 0.05f)
            reflectiveCurveToRelative(-0.14f, 0.09f, -0.19f, 0.17f)
            reflectiveCurveToRelative(-0.09f, 0.19f, -0.11f, 0.32f)
            reflectiveCurveToRelative(-0.04f, 0.29f, -0.04f, 0.48f)
            verticalLineToRelative(0.97f)
            curveToRelative(0.0f, 0.19f, 0.01f, 0.35f, 0.04f, 0.48f)
            reflectiveCurveToRelative(0.06f, 0.24f, 0.11f, 0.32f)
            reflectiveCurveToRelative(0.11f, 0.14f, 0.19f, 0.17f)
            reflectiveCurveToRelative(0.16f, 0.05f, 0.25f, 0.05f)
            reflectiveCurveToRelative(0.18f, -0.02f, 0.25f, -0.05f)
            reflectiveCurveToRelative(0.14f, -0.09f, 0.19f, -0.17f)
            reflectiveCurveToRelative(0.09f, -0.19f, 0.11f, -0.32f)
            reflectiveCurveToRelative(0.04f, -0.29f, 0.04f, -0.48f)
            verticalLineTo(13.38f)
            close()
        }.build()
    }
}
