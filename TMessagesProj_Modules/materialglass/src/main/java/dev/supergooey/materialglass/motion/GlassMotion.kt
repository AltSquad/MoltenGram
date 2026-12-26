package dev.supergooey.materialglass.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How Material Glass moves, in one place: every spring the components use,
 * and the few formulas that choreograph them. `docs/motion.md` says why each
 * one is what it is.
 *
 * The components' own `...Defaults` point here, so a component of yours that
 * uses these moves like the rest. Outside Compose, each [GlassSpring] also
 * comes as a cubic-bezier and duration ([GlassSpring.bezier]).
 */
object GlassMotion {

    // --- Press: the actor, its shape, and the neighbors giving way ---

    /**
     * The pressed piece growing. M3 Expressive's slow spatial spring; in
     * Compose use [pressSpec], which follows the theme's motion scheme.
     */
    val Press = GlassSpring(dampingRatio = 0.8f, stiffness = 200f)

    /**
     * The pressed piece's corners. M3 Expressive's fast spatial spring, so the
     * shape gets there before the size and it reads as a squish. In Compose
     * use [squishSpec].
     */
    val Squish = GlassSpring(dampingRatio = 0.6f, stiffness = 800f)

    /** The pressed piece's neighbors: soft, so they lag it, and bouncy, so they come back past their size. */
    val Shove = GlassSpring(dampingRatio = 0.45f, stiffness = 60f)

    /** [Press] for settled controls (split button, button group, icon button): M3's standard slow spatial spring. */
    val CalmPress = GlassSpring(dampingRatio = 0.9f, stiffness = 300f)

    /** [Squish] for settled controls: M3's standard fast spatial spring. */
    val CalmSquish = GlassSpring(dampingRatio = 0.9f, stiffness = 1400f)

    /** [Shove] for settled controls: still behind the press, but without the bounce. */
    val CalmShove = GlassSpring(dampingRatio = 0.9f, stiffness = 150f)

    /** How much a fully pressed piece scales up. */
    const val PressScale = 1.12f

    /**
     * How far a press has to get before a release may spring it back, so a
     * quick tap still plays almost the whole press.
     */
    const val PressReleaseThreshold = 0.75f

    // --- Selection: one pill sliding between siblings ---

    /** The edge of a sliding pill (or thumb) that leads the way. */
    val SelectionLeading = GlassSpring(dampingRatio = 0.7f, stiffness = 700f)

    /** The edge behind it, which catches up: the distance between the two is the stretch. */
    val SelectionTrailing = GlassSpring(dampingRatio = 0.8f, stiffness = 300f)

    /** Siblings trading width as the selection moves, and labels making room for an icon. */
    val SelectionResize = GlassSpring(dampingRatio = 0.8f, stiffness = 380f)

    /** A piece turning on or off in place: its corners, tint and mark. */
    val Checked = GlassSpring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = ProgressThreshold)

    // --- Travel: pieces coming out of each other ---

    /** Out: flings past its spot and settles back. */
    val Expand = GlassSpring(Spring.DampingRatioLowBouncy, Spring.StiffnessVeryLow, ProgressThreshold)

    /** In: slides home without a bounce. */
    val Collapse = GlassSpring(Spring.DampingRatioNoBouncy, Spring.StiffnessVeryLow, ProgressThreshold)

    /** [Expand] for something small or that you're waiting on: a menu, a search field, a snackbar. */
    val QuickExpand = GlassSpring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow, ProgressThreshold)

    /** [Collapse] to go with [QuickExpand]. */
    val QuickCollapse = GlassSpring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, ProgressThreshold)

    /** A small piece appearing out of nothing, like a badge. */
    val Pop = GlassSpring(dampingRatio = 0.6f, stiffness = 400f, visibilityThreshold = ProgressThreshold)

    // --- The radial menu, which follows a finger and so is quicker ---

    val RadialExpand = GlassSpring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow, ProgressThreshold)
    val RadialCollapse = GlassSpring(Spring.DampingRatioNoBouncy, 700f, ProgressThreshold)
    val RadialDismiss = GlassSpring(Spring.DampingRatioNoBouncy, 600f, ProgressThreshold)
    val RadialOpen = GlassSpring(0.65f, 400f, ProgressThreshold)
    val RadialClose = GlassSpring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, ProgressThreshold)
    val RadialSelection = GlassSpring(dampingRatio = 0.55f, stiffness = 500f)
    val RadialShove = GlassSpring(dampingRatio = 0.45f, stiffness = 180f)

    // --- Color: never bounces ---

    /** Tints and content colors changing. M3's default effects spring; in Compose use [tintSpec]. */
    val Tint = GlassSpring(dampingRatio = 1f, stiffness = 1600f)

    /** One icon crossfading into another. M3's fast effects spring; in Compose use [iconSwapSpec]. */
    val IconSwap = GlassSpring(dampingRatio = 1f, stiffness = 3800f)

    /** Every spring above by name, e.g. to export them. */
    val springs: Map<String, GlassSpring> = linkedMapOf(
        "Press" to Press,
        "Squish" to Squish,
        "Shove" to Shove,
        "CalmPress" to CalmPress,
        "CalmSquish" to CalmSquish,
        "CalmShove" to CalmShove,
        "SelectionLeading" to SelectionLeading,
        "SelectionTrailing" to SelectionTrailing,
        "SelectionResize" to SelectionResize,
        "Checked" to Checked,
        "Expand" to Expand,
        "Collapse" to Collapse,
        "QuickExpand" to QuickExpand,
        "QuickCollapse" to QuickCollapse,
        "Pop" to Pop,
        "RadialExpand" to RadialExpand,
        "RadialCollapse" to RadialCollapse,
        "RadialDismiss" to RadialDismiss,
        "RadialOpen" to RadialOpen,
        "RadialClose" to RadialClose,
        "RadialSelection" to RadialSelection,
        "RadialShove" to RadialShove,
        "Tint" to Tint,
        "IconSwap" to IconSwap,
    )

    /** [Press], as the theme's motion scheme has it. */
    @Composable
    @ReadOnlyComposable
    fun <T> pressSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowSpatialSpec()

    /** [Squish], as the theme's motion scheme has it. */
    @Composable
    @ReadOnlyComposable
    fun <T> squishSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

    /** [Tint], as the theme's motion scheme has it. */
    @Composable
    @ReadOnlyComposable
    fun <T> tintSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

    /** [IconSwap], as the theme's motion scheme has it. */
    @Composable
    @ReadOnlyComposable
    fun <T> iconSwapSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()

    /** Playful going out, calm coming in: [Expand] or [Collapse], at [stiffness]. */
    fun travel(out: Boolean, stiffness: Float = Spring.StiffnessVeryLow): GlassSpring =
        (if (out) Expand else Collapse).copy(stiffness = stiffness)

    // --- Choreography: everything a traveling piece does, remapped from its one spring ---

    /** How far traveling pieces reach to blob, at the top of the [bell]. */
    val TravelMergeRadius: Dp = 60.dp

    /** The fraction of a collapse a piece slides at full size before it shrinks away. */
    const val ShrinkDelay = 0.35f

    /** The fraction of an expand a piece travels as a bead before it unrolls. */
    const val WidenDelay = 0.6f

    /** The fraction of a collapse over which the content fades out: gone before any blobbing. */
    const val ContentFadeEnd = 0.2f

    /** Between consecutive pieces setting off: nearest the source first out, farthest first in. */
    const val StaggerDelayMillis = 40L

    /**
     * The merge bell, `4t(1 - t)`: 0 at both ends of a trip and 1 half way.
     * Multiply a merge radius by it and shapes are gooey only while they
     * move. 0 past either end, so an overshoot never blobs.
     */
    fun bell(t: Float): Float = (4f * t * (1f - t)).coerceIn(0f, 1f)

    /** Where [t] is between [from] and [to], 0 to 1: a sub-phase of a longer motion. */
    fun phase(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

    /** How far a piece has shrunk away, at [expansion] (0 tucked, 1 out). */
    fun shrink(expansion: Float, delay: Float = ShrinkDelay): Float = phase(1f - expansion, delay, 1f)

    /** How far a piece has unrolled from a bead, at [expansion]. */
    fun widen(expansion: Float, delay: Float = WidenDelay): Float = phase(expansion, delay, 1f)

    /** How visible a piece's content is, at [expansion]. */
    fun contentAlpha(expansion: Float, fadeEnd: Float = ContentFadeEnd): Float = 1f - phase(1f - expansion, 0f, fadeEnd)

    /** When piece [index] of [count] sets off: 0 is nearest the source. */
    fun staggerDelay(index: Int, count: Int, out: Boolean, step: Long = StaggerDelayMillis): Long =
        (if (out) index else count - 1 - index).coerceAtLeast(0) * step
}

/** Progress springs run on a value from 0 to 1; the default threshold would snap their tail. */
private const val ProgressThreshold = 0.0001f
