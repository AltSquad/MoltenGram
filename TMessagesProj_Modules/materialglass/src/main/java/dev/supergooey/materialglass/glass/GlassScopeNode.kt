package dev.supergooey.materialglass.glass

import android.graphics.RuntimeShader
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor

/**
 * One glass shape as the shader sees it: a rounded rect in scope pixels, with
 * its corners resolved to physical (left/right) corners.
 * `tint`'s alpha is the tint's strength (0 = clear glass), its rgb the color
 * mixed into the refracted backdrop.
 */
internal data class GlassBounds(
    val center: Offset,
    val halfSize: Size,
    val cornerRadii: GlassCornerRadii,
    val tint: Color = Color.Transparent,
    val mergeRadius: Float = 0f,
)

internal data class GlassScopeElement(
    val scope: GlassScopeImpl,
    val appearance: GlassAppearance,
    val drawBackdropToScreen: Boolean,
    val clipToScope: Boolean = false,
) : ModifierNodeElement<GlassScopeNode>() {
    override fun create() = GlassScopeNode(scope, appearance, drawBackdropToScreen, clipToScope)

    override fun update(node: GlassScopeNode) = node.update(scope, appearance, drawBackdropToScreen, clipToScope)
}

/**
 * The [GlassScope]'s root. Draws, in order:
 * 1. the scope's content, captured as the backdrop (glass elements draw
 *    nothing in place, so they aren't in it), and painted to screen when
 *    [drawBackdropToScreen] is `true`;
 * 2. per batch (a [GlassGroup], or a lone element): the batch's glass, then
 *    each member's content layer on top.
 */
internal class GlassScopeNode(
    private var scope: GlassScopeImpl,
    private var appearance: GlassAppearance,
    private var drawBackdropToScreen: Boolean,
    private var clipToScope: Boolean,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var coordinates: LayoutCoordinates? = null
    private var backdrop: GlassBackdrop? = null
    private val renderers = mutableMapOf<Any, GlassBatchRenderer>()
    private val overlayClipPath = Path()

    override fun onAttach() {
        scope.root = this
    }

    override fun onDetach() {
        if (scope.root === this) scope.root = null
        coordinates = null
        renderers.values.forEach { it.release() }
        renderers.clear()
        backdrop?.release()
        backdrop = null
    }

    fun update(
        scope: GlassScopeImpl,
        appearance: GlassAppearance,
        drawBackdropToScreen: Boolean,
        clipToScope: Boolean,
    ) {
        if (scope !== this.scope) {
            if (this.scope.root === this) this.scope.root = null
            this.scope = scope
            scope.root = this
        }
        this.appearance = appearance
        this.drawBackdropToScreen = drawBackdropToScreen
        this.clipToScope = clipToScope
        invalidateDraw()
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val backdrop = backdrop
            ?: createGlassBackdrop(currentValueOf(LocalGraphicsContext)).also { backdrop = it }
        with(backdrop) { drawScopeContent(drawBackdropToScreen) }

        val root = coordinates?.takeIf { it.isAttached } ?: return
        val batches = batchElements(root)
        val scopeBounds = IntRect(0, 0, ceil(size.width).toInt(), ceil(size.height).toInt())

        val drawOverlay: DrawScope.() -> Unit = {
            // Overlay mode: keep the captured layer in the on-screen display tree
            // (some HWUI builds drop layers only reachable through RenderEffect
            // surfaces), but only inside the glass shapes, which the glass covers.
            if (!drawBackdropToScreen && batches.isNotEmpty()) {
                val clip = overlayClipPath
                clip.rewind()
                var hasClip = false
                for (batch in batches) {
                    for (member in batch.members) {
                        val b = member.bounds
                        if (b.halfSize.width <= 0f || b.halfSize.height <= 0f) continue
                        val sdf = member.sdfData
                        if (sdf != null) {
                            // Keep contentLayer alive strictly inside the shape's deepest interior disc
                            // without allocating a Path copy every frame.
                            val safeR = minOf(b.halfSize.width, b.halfSize.height) * sdf.anchorRadiusFrac
                            if (safeR > 0.5f) {
                                val ax = b.center.x + b.halfSize.width * sdf.anchorNormX
                                val ay = b.center.y + b.halfSize.height * sdf.anchorNormY
                                clip.addOval(Rect(ax - safeR, ay - safeR, ax + safeR, ay + safeR))
                                hasClip = true
                            }
                            continue
                        }
                        val hw = (b.halfSize.width - 1.5f).coerceAtLeast(0f)
                        val hh = (b.halfSize.height - 1.5f).coerceAtLeast(0f)
                        if (hw <= 0f || hh <= 0f) continue
                        val r = b.cornerRadii
                        clip.addRoundRect(
                            RoundRect(
                                left = b.center.x - hw,
                                top = b.center.y - hh,
                                right = b.center.x + hw,
                                bottom = b.center.y + hh,
                                topLeftCornerRadius = CornerRadius((r.topLeft - 1.5f).coerceAtLeast(0f)),
                                topRightCornerRadius = CornerRadius((r.topRight - 1.5f).coerceAtLeast(0f)),
                                bottomRightCornerRadius = CornerRadius((r.bottomRight - 1.5f).coerceAtLeast(0f)),
                                bottomLeftCornerRadius = CornerRadius((r.bottomLeft - 1.5f).coerceAtLeast(0f)),
                            ),
                        )
                        hasClip = true
                    }
                }
                if (hasClip) {
                    clipPath(clip) { with(backdrop) { drawCaptured() } }
                }
            }

            for (batch in batches) {
                val renderer = renderers.getOrPut(batch.key) { GlassBatchRenderer(backdrop.createSurface()) }
                // A group's members share one shader, so its first member's
                // appearance stands for the whole batch.
                val batchAppearance = batch.members.first().node.appearance ?: appearance
                with(renderer) { draw(batch, batchAppearance, scopeBounds) }
                for (member in batch.members) {
                    val content = member.node.contentLayer ?: continue
                    // The content shrinks and fades with any [glassShrink] above it.
                    content.alpha = member.shrink.coerceIn(0f, 1f)
                    translate(member.topLeft.x, member.topLeft.y) {
                        scale(member.shrink, pivot = Offset.Zero) { drawLayer(content) }
                    }
                }
            }
        }

        if (clipToScope) {
            clipRect(0f, 0f, size.width, size.height) { drawOverlay() }
        } else {
            drawOverlay()
        }

        // Release renderers for groups (or lone elements) that went away.
        val live = batches.mapTo(HashSet()) { it.key }
        renderers.entries.removeAll { (key, renderer) ->
            (key !in live).also { stale -> if (stale) renderer.release() }
        }
    }

    /**
     * Splits the scope's elements into batches in registration order: each
     * group is one batch of up to [MAX_GLASS_SHAPES] members (and at most one
     * custom-SDF member; extras draw alone), and each ungrouped element is a
     * batch of its own.
     */
    private fun DrawScope.batchElements(root: LayoutCoordinates): List<GlassBatch> {
        val grouped = LinkedHashMap<Any, MutableList<GlassMember>>()
        for (node in scope.elements) {
            val member = node.memberIn(root, this) ?: continue
            val batchKey: Any = node.group ?: node
            grouped.getOrPut(batchKey) { mutableListOf() } += member
        }
        return buildList {
            for ((key, members) in grouped) {
                val mergeRadius = (key as? GlassGroup)?.mergeRadius ?: 0.dp
                val primary = ArrayList<GlassMember>(minOf(members.size, MAX_GLASS_SHAPES))
                val overflow = ArrayList<GlassMember>()
                var hasCustom = false
                for (member in members) {
                    val isCustom = member.sdfData != null
                    if (primary.size < MAX_GLASS_SHAPES && !(isCustom && hasCustom)) {
                        primary += member
                        if (isCustom) hasCustom = true
                    } else {
                        overflow += member
                    }
                }
                if (primary.isNotEmpty()) {
                    add(GlassBatch(key, mergeRadius, primary))
                }
                for (extra in overflow) {
                    add(GlassBatch(extra.node, 0.dp, listOf(extra)))
                }
            }
        }
    }
}

private data class GlassMember(
    val node: GlassElementNode,
    /** Where the content draws, after any [glassShrink]. */
    val topLeft: Offset,
    /** How much [glassShrink]s above the element scale its content. */
    val shrink: Float,
    val bounds: GlassBounds,
    val sdfData: GlassSdfData? = null,
)

private class GlassBatch(
    val key: Any,
    val mergeRadius: Dp,
    val members: List<GlassMember>,
)

private fun GlassElementNode.memberIn(root: LayoutCoordinates, density: Density): GlassMember? {
    val coords = coordinates?.takeIf { it.isAttached } ?: return null
    val topLeft = root.localPositionOf(coords, Offset.Zero)
    val width = coords.size.width.toFloat()
    val height = coords.size.height.toFloat()
    if (width <= 0f || height <= 0f) return null
    val center = topLeft + Offset(width / 2f, height / 2f)
    val shrink = glassShrink(root, center)
    // Shrunk all the way away: skip the shader pass entirely.
    if (shrink.scale <= 0f) return null
    val shape = resolveShape(density, Size(width, height))
    val glassScale = shape.scale * shrink.scale
    if (glassScale <= 0f) return null
    val halfWidth = width / 2f * glassScale
    val halfHeight = height / 2f * glassScale
    if (halfWidth <= 0f || halfHeight <= 0f) return null
    val radii = shape.corners.resolve(currentValueOf(LocalLayoutDirection)) { with(density) { it.toPx() } }
    val pathFn = customPath
    val sdfData = if (pathFn != null) {
        val w = halfWidth * 2f
        val h = halfHeight * 2f
        val key = customPathKey?.invoke()
        (if (key != null) GlassSdf.get(key, w, h) else null) ?: run {
            val raw = pathFn(Size(w, h))
            GlassSdf.fromPath(key, raw.asAndroidPath(), w, h)
        }
    } else {
        null
    }
    return GlassMember(
        node = this,
        topLeft = shrink.apply(topLeft),
        shrink = shrink.scale,
        bounds = GlassBounds(
            center = shrink.apply(center),
            halfSize = Size(halfWidth, halfHeight),
            cornerRadii = radii * glassScale,
            tint = shape.tint,
            mergeRadius = with(density) { shape.mergeRadius.toPx() },
        ),
        sdfData = sdfData,
    )
}

/**
 * Draws one batch's glass. Owns the batch's shader (uniforms are per batch)
 * and backdrop surface. The surface only covers the batch's shapes, grown by
 * how far the shader can reach, instead of the whole scope.
 */
private class GlassBatchRenderer(private val surface: GlassBackdrop.Surface) {
    private val shader = RuntimeShader(GlassShaderSource)
    private val uniformBuffers = GlassUniformBuffers()
    private var cachedEffect: android.graphics.RenderEffect? = null
    private var cachedBlurRadiusPx: Float = -1f
    private var cachedBounds: IntRect? = null
    private var cachedAppearance: GlassAppearance? = null
    private var cachedShapes: List<GlassBounds>? = null
    private var cachedCustomIdx: Int = -1
    private var cachedCustomSdf: GlassSdfData? = null
    private var effectDirty: Boolean = true

    fun DrawScope.draw(batch: GlassBatch, appearance: GlassAppearance, scopeBounds: IntRect) {
        // The group's radius is every member's floor.
        val groupMergePx = batch.mergeRadius.toPx()
        val activeMembers = batch.members.filter { it.bounds.halfSize.width > 0f && it.bounds.halfSize.height > 0f }
        if (activeMembers.isEmpty()) return
        val shapes = activeMembers.map { it.bounds.copy(mergeRadius = maxOf(it.bounds.mergeRadius, groupMergePx)) }
        val customIdx = activeMembers.indexOfFirst { it.sdfData != null }
        val customSdf = if (customIdx >= 0) activeMembers[customIdx].sdfData else null
        val blurRadiusPx = appearance.blurRadius.toPx()
        val reach = maxOf(glassSampleReach(appearance, shapes.maxOf { it.mergeRadius }, blurRadiusPx), 2f)
        val bounds = shapes
            .map { Rect(it.center - Offset(it.halfSize.width, it.halfSize.height), it.halfSize * 2f) }
            .reduce(Rect::union)
            .inflate(reach)
            .roundOut()
            .intersect(scopeBounds)
        if (bounds.isEmpty) return

        val needsEffectUpdate = effectDirty ||
            cachedEffect == null ||
            cachedBlurRadiusPx != blurRadiusPx ||
            cachedBounds != bounds ||
            cachedAppearance != appearance ||
            cachedShapes != shapes ||
            cachedCustomIdx != customIdx ||
            cachedCustomSdf !== customSdf
        if (needsEffectUpdate) {
            shader.setGlassAppearanceUniforms(this, appearance)
            shader.setGlassGeometryUniforms(
                shapes = shapes,
                origin = Offset(bounds.left.toFloat(), bounds.top.toFloat()),
                surfaceWidth = bounds.width.toFloat(),
                surfaceHeight = bounds.height.toFloat(),
                customIdx = customIdx,
                customSdf = customSdf,
                buffers = uniformBuffers,
            )
            cachedEffect = glassRenderEffect(shader, blurRadiusPx)
            cachedBlurRadiusPx = blurRadiusPx
            cachedBounds = bounds
            cachedAppearance = appearance
            cachedShapes = shapes
            cachedCustomIdx = customIdx
            cachedCustomSdf = customSdf
            effectDirty = false
        }
        val effect = cachedEffect ?: return
        with(surface) { draw(bounds, effect) }
    }

    fun release() {
        cachedEffect = null
        effectDirty = true
        surface.release()
    }
}

private fun Rect.union(other: Rect) = Rect(
    left = minOf(left, other.left),
    top = minOf(top, other.top),
    right = maxOf(right, other.right),
    bottom = maxOf(bottom, other.bottom),
)

private fun Rect.roundOut() = IntRect(
    left = floor(left).toInt(),
    top = floor(top).toInt(),
    right = ceil(right).toInt(),
    bottom = ceil(bottom).toInt(),
)
