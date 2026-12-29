package dev.supergooey.materialglass.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

internal data class GlassElement(
    val scope: GlassScopeImpl,
    val corners: GlassCorners,
    val tint: Color,
    val group: GlassGroup?,
    val scale: Float,
    val appearance: GlassAppearance?,
    val mergeRadius: Dp,
    val shape: (GlassShapeScope.() -> Unit)?,
    val customPath: ((Size) -> Path)? = null,
    val customPathKey: (() -> String)? = null,
) : ModifierNodeElement<GlassElementNode>() {
    override fun create() =
        GlassElementNode(scope, corners, tint, group, scale, appearance, mergeRadius, shape, customPath, customPathKey)

    override fun update(node: GlassElementNode) =
        node.update(scope, corners, tint, group, scale, appearance, mergeRadius, shape, customPath, customPathKey)
}

/**
 * One glass element. Draws nothing in place: it records its content into
 * [contentLayer] and tracks its [coordinates], and the scope's
 * [GlassScopeNode] draws the glass and then that layer in its overlay. Because
 * nothing is drawn in place, the scope's backdrop capture never contains this
 * element, so its glass can't end up refracting itself.
 */
internal class GlassElementNode(
    scope: GlassScopeImpl,
    corners: GlassCorners,
    tint: Color,
    group: GlassGroup?,
    scale: Float,
    appearance: GlassAppearance?,
    mergeRadius: Dp,
    shape: (GlassShapeScope.() -> Unit)?,
    customPath: ((Size) -> Path)? = null,
    customPathKey: (() -> String)? = null,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    TraversableNode,
    CompositionLocalConsumerModifierNode {

    /** So inline glass on this glass can tell it's part of its content. */
    override val traverseKey: Any = GlassShrinkKey

    var scope: GlassScopeImpl = scope
        private set
    var corners: GlassCorners = corners
        private set
    var tint: Color = tint
        private set
    var group: GlassGroup? = group
        private set
    var scale: Float = scale
        private set
    var appearance: GlassAppearance? = appearance
        private set
    var mergeRadius: Dp = mergeRadius
        private set
    private var shape: (GlassShapeScope.() -> Unit)? = shape
    var customPath: ((Size) -> Path)? = customPath
        private set
    var customPathKey: (() -> String)? = customPathKey
        private set

    private val resolved = GlassShape()

    /** This frame's shape. Animated values [shape] reads redraw the scope. */
    fun resolveShape(density: Density, size: Size): GlassShape = resolved.also {
        it.reset(density, size)
        it.corners = corners
        it.tint = tint
        it.scale = scale
        it.mergeRadius = mergeRadius
        shape?.invoke(it)
    }

    var coordinates: LayoutCoordinates? = null
        private set
    var contentLayer: GraphicsLayer? = null
        private set

    override fun onAttach() {
        scope.register(this)
    }

    override fun onDetach() {
        scope.unregister(this)
        coordinates = null
        contentLayer?.let { currentValueOf(LocalGraphicsContext).releaseGraphicsLayer(it) }
        contentLayer = null
    }

    fun update(
        scope: GlassScopeImpl,
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
        shape: (GlassShapeScope.() -> Unit)?,
        customPath: ((Size) -> Path)? = null,
        customPathKey: (() -> String)? = null,
    ) {
        if (scope !== this.scope) {
            this.scope.unregister(this)
            this.scope = scope
            scope.register(this)
        }
        this.corners = corners
        this.tint = tint
        this.group = group
        this.scale = scale
        this.appearance = appearance
        this.mergeRadius = mergeRadius
        this.shape = shape
        this.customPath = customPath
        this.customPathKey = customPathKey
        // Appearance-only changes (e.g. an animated scale) don't move the
        // node, so onGloballyPositioned won't redraw the overlay for them.
        scope.invalidate()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        scope.invalidate()
    }

    override fun ContentDrawScope.draw() {
        val layer = contentLayer
            ?: currentValueOf(LocalGraphicsContext).createGraphicsLayer().also { contentLayer = it }
        // Recorded, not drawn: the scope draws it above the glass. Later
        // re-records (ripples, etc.) reach the overlay without redrawing it,
        // since the overlay only references this layer.
        layer.record { this@draw.drawContent() }
    }
}
