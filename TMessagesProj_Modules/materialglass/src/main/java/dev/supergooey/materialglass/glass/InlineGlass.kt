package dev.supergooey.materialglass.glass

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Paint as ComposePaint

/**
 * A [GlassScope] for controls inside scrolling content: the switch in a
 * settings row, a checkbox in a list. Its glass draws where it sits, like
 * anything else, so it scrolls, clips and fades with its parents, and there
 * can be any number of them.
 *
 * It costs far less than a [GlassScope] because nothing is captured. The
 * price is that this glass doesn't know what's behind it: it lets it show
 * through its tint but doesn't bend or blur it, and only refracts what its
 * component says is there ([GlassShapeScope.behind]), like a slider's own
 * track. Members of a [GlassGroup] don't merge either.
 *
 * Use it for the controls in content that scrolls. Use [GlassScope] for
 * whatever floats above it, and for anything whose pieces travel out of each
 * other (the menus, the toolbar, the media controls), which needs merging.
 */
@Composable
fun InlineGlass(content: @Composable GlassScope.() -> Unit) {
    InlineGlassScope.content()
}

/**
 * Inline glass for a part of a component, whatever scope the component is in:
 * a thumb or a pill that sits on another piece of glass. It draws into that
 * glass's content, which is on top of it, where captured glass would only see
 * the screen behind both.
 */
internal fun Modifier.inlineGlass(appearance: GlassAppearance, shape: GlassShapeScope.() -> Unit): Modifier =
    this then InlineGlassElement(GlassCorners(0.dp), Color.Transparent, 1f, appearance, shape)

internal object InlineGlassScope : GlassScope {
    override val isInline get() = true

    override fun Modifier.glass(
        corners: GlassCorners,
        tint: Color,
        group: GlassGroup?,
        scale: Float,
        appearance: GlassAppearance?,
        mergeRadius: Dp,
    ): Modifier = this then InlineGlassElement(corners, tint, scale, appearance ?: DefaultAppearance, null)

    override fun Modifier.glass(
        group: GlassGroup?,
        appearance: GlassAppearance?,
        shape: GlassShapeScope.() -> Unit,
    ): Modifier = this then InlineGlassElement(GlassCorners(0.dp), Color.Transparent, 1f, appearance ?: DefaultAppearance, shape)

    private val DefaultAppearance = GlassAppearance()
}

private data class InlineGlassElement(
    val corners: GlassCorners,
    val tint: Color,
    val scale: Float,
    val appearance: GlassAppearance,
    val shape: (GlassShapeScope.() -> Unit)?,
) : ModifierNodeElement<InlineGlassNode>() {
    override fun create() = InlineGlassNode(this)

    override fun update(node: InlineGlassNode) {
        node.element = this
        node.invalidateDraw()
    }
}

/** Draws the glass, then the content on it, both in place. */
private class InlineGlassNode(var element: InlineGlassElement) :
    Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    TraversableNode {

    override val traverseKey: Any = GlassShrinkKey

    private val shape = GlassShape()
    private var coordinates: LayoutCoordinates? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() {
        shape.reset(this, size)
        shape.corners = element.corners
        shape.tint = element.tint
        shape.scale = element.scale
        element.shape?.invoke(shape)

        val shrink = coordinates?.takeIf { it.isAttached }
            ?.let { glassShrink(it, center, withinGlass = true) }
            ?: GlassShrink.None
        if (shrink.scale <= 0f) return
        if (shrink === GlassShrink.None) {
            drawInlineGlass(shape, element.appearance)
            drawContent()
            return
        }
        // The content fades as it shrinks, as in the captured overlay.
        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(shrink.offset.x, shrink.offset.y)
            canvas.scale(shrink.scale, shrink.scale)
            drawInlineGlass(shape, element.appearance)
            canvas.saveLayer(Rect(Offset.Zero, size), ComposePaint().apply { alpha = shrink.scale.coerceIn(0f, 1f) })
            drawContent()
            canvas.restore()
            canvas.restore()
        }
    }
}

/**
 * One shader for all inline glass. Setting its uniforms doesn't touch what's
 * already recorded: every draw takes its own snapshot of them.
 */
private object InlineShader {
    val shader = RuntimeShader(InlineGlassShaderSource)
    val paint = Paint().apply { shader = this@InlineShader.shader }
}

private fun DrawScope.drawInlineGlass(shape: GlassShape, appearance: GlassAppearance) {
    val half = Size(size.width / 2f * shape.scale, size.height / 2f * shape.scale)
    if (half.width <= 0f || half.height <= 0f) return
    val radii = shape.corners.resolve(layoutDirection) { it.toPx() } * shape.scale
    val canvas = drawContext.canvas.nativeCanvas
    val left = center.x - half.width
    val top = center.y - half.height
    val right = center.x + half.width
    val bottom = center.y + half.height
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !canvas.isHardwareAccelerated) {
        // Runtime shaders need API 33+ and the GPU. On older devices, screenshots or previews: flat tint.
        val radius = radii.topLeft.coerceIn(0f, minOf(half.width, half.height))
        val flat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shape.tint.toArgb() }
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, flat)
        return
    }
    val bevel = appearance.bevelWidth.toPx().coerceAtLeast(1f)
    InlineShader.shader.apply {
        setFloatUniform("center", center.x, center.y)
        setFloatUniform("halfSize", half.width, half.height)
        setFloatUniform("radii", radii.topLeft, radii.topRight, radii.bottomRight, radii.bottomLeft)
        setFloatUniform("bevelWidth", bevel)
        setFloatUniform("slope", appearance.extrusion.toPx() / bevel)
        setFloatUniform("strength", appearance.strength)
        setFloatUniform("aberration", appearance.aberration)
        setFloatUniform("rimStrength", appearance.rimStrength.coerceAtLeast(0f))
        setFloatUniform("rimFloor", appearance.rimFloor.coerceIn(0f, 1f))
        setFloatUniform("shadeStrength", appearance.shadeStrength.coerceAtLeast(0f))
        setPremultiplied("tint", shape.tint)
        val bar = shape.bar
        setFloatUniform("bar", bar?.left ?: 0f, bar?.top ?: 0f, bar?.right ?: 0f, bar?.bottom ?: 0f)
        setFloatUniform("barSplit", shape.barSplit)
        setPremultiplied("barLeft", shape.barLeft)
        setPremultiplied("barRight", shape.barRight)
    }
    canvas.drawRect(left - 1f, top - 1f, right + 1f, bottom + 1f, InlineShader.paint)
}

private fun RuntimeShader.setPremultiplied(name: String, color: Color) {
    val c = color.convert(ColorSpaces.Srgb)
    setFloatUniform(name, c.red * c.alpha, c.green * c.alpha, c.blue * c.alpha, c.alpha)
}
