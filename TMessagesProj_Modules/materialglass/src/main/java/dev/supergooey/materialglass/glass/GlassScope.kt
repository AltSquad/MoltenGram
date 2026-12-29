package dev.supergooey.materialglass.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Receiver scope of [GlassScope]. Glass declared with [glass] doesn't draw
 * where it sits in the tree: like a shared element in a SharedTransitionScope,
 * it's lifted into an overlay that the [GlassScope] draws above the rest of
 * its content. Everything else in the scope is what the glass refracts, so a
 * glass element can live anywhere in the scope, including inside the content
 * it sits on (e.g. a glass slider thumb refracting both its own rail and the
 * screen behind it).
 *
 * [InlineGlass] is the other kind of scope: its glass draws in place, for
 * controls in a list.
 */
@Stable
sealed interface GlassScope {
    /** True in [InlineGlass], where glass can't merge and its parent probably scrolls. */
    val isInline: Boolean

    /**
     * Renders this node as a glass rounded rect, with the node's content (and
     * everything after this modifier in the chain) on top of the glass.
     * Modifiers before this one still draw in place, so put clips and
     * graphicsLayers that should affect the content after it.
     *
     * Trade-offs of the overlay: the glass and its content draw above all
     * non-glass content in the scope, and ancestor clips, alpha and transforms
     * between the scope and this node don't apply to them.
     *
     * @param corners per-corner radii of the rounded-rect shape; values past
     * half the shortest side clamp to a stadium.
     * @param tint color mixed into the refracted backdrop; alpha is strength.
     * @param group glass sharing a group renders as one surface and blobs
     * together within the group's merge radius. Without a group the glass draws
     * on its own and never merges.
     * @param scale scales the glass shape about its center, independent of
     * layout, e.g. to shrink the glass away while the node keeps its size.
     * @param appearance overrides the [GlassScope]'s appearance for this
     * glass, e.g. a component's own tuned look. A group renders with its first
     * member's appearance, so give every member the same one.
     * @param mergeRadius how far this glass reaches to blob with the rest of
     * its [group], on top of the group's own [GlassGroup.mergeRadius]: two
     * neighbors blob within the larger of their radii. Animate it to make one
     * member reach for its neighbors, e.g. while pressed.
     */
    fun Modifier.glass(
        corners: GlassCorners,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
    ): Modifier

    /**
     * [glass] rendered using an exact signed distance field generated from
     * [customPath] (in local node coordinates for the given [Size]), so custom
     * silhouettes refract, rim-light, and smooth-union merge inside their
     * [group].
     */
    fun Modifier.glass(
        corners: GlassCorners,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
        customPath: ((Size) -> Path)?,
    ): Modifier = glass(corners, tint, group, scale, appearance, mergeRadius)

    /**
     * Same as the [customPath] overload, with an optional [customPathKey]
     * supplier so the generated SDF hits the LRU cache across morph frames.
     */
    fun Modifier.glass(
        corners: GlassCorners,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
        customPath: ((Size) -> Path)?,
        customPathKey: (() -> String)?,
    ): Modifier = glass(corners, tint, group, scale, appearance, mergeRadius, customPath)

    /** [glass] with the same [cornerRadius] on every corner. */
    fun Modifier.glass(
        cornerRadius: Dp,
        tint: Color = Color.Transparent,
        group: GlassGroup? = null,
        scale: Float = 1f,
        appearance: GlassAppearance? = null,
        mergeRadius: Dp = 0.dp,
    ): Modifier = glass(GlassCorners(cornerRadius), tint, group, scale, appearance, mergeRadius)

    /**
     * [glass] whose shape, tint and reach are set by [shape] each time the
     * glass draws, not when it composes. Read animated values in it and
     * they redraw the glass without recomposing anything.
     *
     * ```
     * Modifier.glass(group) {
     *     corners = GlassCorners(lerp(28.dp, 16.dp, press.value))
     *     scale = 1f + 0.12f * press.value
     *     tint = color.copy(alpha = 0.75f)
     * }
     * ```
     */
    fun Modifier.glass(
        group: GlassGroup? = null,
        appearance: GlassAppearance? = null,
        shape: GlassShapeScope.() -> Unit,
    ): Modifier
}

/**
 * What [GlassScope.glass]'s draw-time form sets. Every property starts at the
 * same default as the parameter of the same name, each time it draws.
 */
interface GlassShapeScope : Density {
    /** The node's size in px, before [scale]. */
    val size: Size

    var corners: GlassCorners
    var tint: Color
    var scale: Float
    var mergeRadius: Dp

    /**
     * Tells glass that can't see what's behind it ([InlineGlass]) what is: a
     * round-ended [bar], in px from this node's top left, that is [left] up
     * to the x of [split] and [right] after it. The track under a slider's
     * or a switch's thumb. Captured glass ignores it: it has the real pixels.
     */
    fun behind(bar: Rect, left: Color, right: Color = left, split: Float = bar.right)
}

/** The one implementation, kept by each glass node and refilled every draw. */
internal class GlassShape : GlassShapeScope {
    override var density = 1f
    override var fontScale = 1f
    override var size = Size.Zero
    override var corners = GlassCorners(0.dp)
    override var tint = Color.Transparent
    override var scale = 1f
    override var mergeRadius = 0.dp

    var bar: Rect? = null
    var barLeft = Color.Transparent
    var barRight = Color.Transparent
    var barSplit = 0f

    override fun behind(bar: Rect, left: Color, right: Color, split: Float) {
        this.bar = bar
        barLeft = left
        barRight = right
        barSplit = split
    }

    fun reset(density: Density, size: Size) {
        this.density = density.density
        fontScale = density.fontScale
        this.size = size
        corners = GlassCorners(0.dp)
        tint = Color.Transparent
        scale = 1f
        mergeRadius = 0.dp
        bar = null
    }
}

/**
 * A set of glass elements that render as one merged surface. Pass the same
 * group to each element's [GlassScope.glass]. Capped at [MAX_GLASS_SHAPES]
 * members; extra members draw on their own.
 *
 * @param mergeRadius how far apart members can be and still blob together.
 * Animate it to make members reach for each other as they approach.
 */
@Stable
class GlassGroup(mergeRadius: Dp = 24.dp) {
    var mergeRadius: Dp by mutableStateOf(mergeRadius)
}

/**
 * Hosts glass: captures [content] as the backdrop, then draws every glass
 * element declared inside it (via [GlassScope.glass]) on top, refracting that
 * backdrop.
 *
 * @param appearance the look of any glass that doesn't set its own.
 * @param drawBackdropToScreen whether non-glass backdrop [content] is also
 * painted directly onto the screen. Set `false` for overlay hosts whose
 * backdrop only captures views underneath so areas outside glass shapes stay
 * transparent.
 * @param clipToScope when `true`, clips the glass overlay to the scope's own
 * layout bounds (e.g. scrolling horizontal filter chips).
 */
@Composable
fun GlassScope(
    modifier: Modifier = Modifier,
    appearance: GlassAppearance = GlassAppearance(),
    drawBackdropToScreen: Boolean = true,
    clipToScope: Boolean = false,
    content: @Composable GlassScope.() -> Unit,
) {
    val scope = remember { GlassScopeImpl() }
    Box(modifier = modifier.then(GlassScopeElement(scope, appearance, drawBackdropToScreen, clipToScope))) {
        scope.content()
    }
}

/**
 * The registry tying glass elements to the [GlassScopeNode] that draws them.
 * Elements register in attach order, which is also the order they draw in.
 */
internal class GlassScopeImpl : GlassScope {
    override val isInline get() = false

    internal val elements = mutableListOf<GlassElementNode>()
    internal var root: GlassScopeNode? = null

    internal fun register(element: GlassElementNode) {
        if (element !in elements) elements += element
        invalidate()
    }

    internal fun unregister(element: GlassElementNode) {
        if (elements.remove(element)) invalidate()
    }

    /** Redraws the overlay, e.g. after an element moved or changed. */
    internal fun invalidate() {
        root?.takeIf { it.isAttached }?.invalidateDraw()
    }

    override fun Modifier.glass(
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
    ): Modifier =
        this then GlassElement(this@GlassScopeImpl, corners, tint, group, scale, appearance, mergeRadius, null, null)

    override fun Modifier.glass(
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
        customPath: ((Size) -> Path)?,
    ): Modifier =
        this then GlassElement(this@GlassScopeImpl, corners, tint, group, scale, appearance, mergeRadius, null, customPath, null)

    override fun Modifier.glass(
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
        customPath: ((Size) -> Path)?,
        customPathKey: (() -> String)?,
    ): Modifier =
        this then GlassElement(this@GlassScopeImpl, corners, tint, group, scale, appearance, mergeRadius, null, customPath, customPathKey)

    override fun Modifier.glass(
        group: GlassGroup?,
        appearance: GlassAppearance?,
        shape: GlassShapeScope.() -> Unit,
    ): Modifier =
        this then GlassElement(this@GlassScopeImpl, GlassCorners(0.dp), Color.Transparent, group, 1f, appearance, 0.dp, shape, null)
}
