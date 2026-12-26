package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class GlassBadgeColors(val containerColor: Color, val contentColor: Color)

object GlassBadgeDefaults {
    /** With a number in it. */
    val Size = 18.dp

    /** Without one. */
    val DotSize = 8.dp

    /** Either side of a number too long for a circle. */
    val Padding = 5.dp

    /** Counts past this show as it with a plus. */
    const val MaxCount = 99

    /** Nearly solid: a badge has to be seen before anything else. */
    const val TintAlpha = 0.92f

    /** How much a badge swells when its number changes. */
    const val BumpScale = 0.25f

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Size)

    val PopSpec: AnimationSpec<Float> = GlassMotion.Pop.spec()
    val ShrinkSpec: AnimationSpec<Float> = GlassMotion.QuickCollapse.spec()
    val ResizeSpec: AnimationSpec<Float> = GlassMotion.SelectionResize.spec()

    val labelStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelSmall

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primary,
        contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    ) = GlassBadgeColors(containerColor, contentColor)
}

/**
 * A bead of accent glass with a count, or just a dot when [count] is null.
 * It pops out of nothing, swells when its number changes, stretches as the
 * number gets longer, and shrinks away when it's no longer [visible].
 *
 * It takes no part in what it's on: place it with M3's
 * `BadgedBox(badge = { GlassBadge(3) }) { ... }`, around a glass button or
 * around the icon in one. It takes the space of its full size while hidden.
 *
 * @param contentDescription what the count means, such as "3 new messages".
 * Without it accessibility services read the number alone.
 */
@Composable
fun GlassScope.GlassBadge(
    count: Int?,
    modifier: Modifier = Modifier,
    visible: Boolean = count == null || count > 0,
    contentDescription: String? = null,
    colors: GlassBadgeColors = GlassBadgeDefaults.colors(),
    appearance: GlassAppearance = GlassBadgeDefaults.Appearance,
    tintAlpha: Float = GlassBadgeDefaults.TintAlpha,
) {
    val d = GlassBadgeDefaults
    val shown = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) { shown.animateTo(if (visible) 1f else 0f, if (visible) d.PopSpec else d.ShrinkSpec) }

    // Keeps the last number while it shrinks away.
    var label by remember { mutableIntStateOf(count ?: 0) }
    val bump = remember { Animatable(0f) }
    LaunchedEffect(count) {
        if (count == null || count == label || !visible) return@LaunchedEffect
        label = count
        // Turns back before it settles: a swell, not a pause.
        val swell = launch { bump.animateTo(1f, d.PopSpec) }
        snapshotFlow { bump.value }.first { it > GlassMotion.PressReleaseThreshold }
        swell.cancel()
        bump.animateTo(0f, d.PopSpec)
    }
    // The width follows the number's on a spring; -1 until it's measured once.
    val width = remember { Animatable(-1f) }
    var wanted by remember { mutableIntStateOf(-1) }
    LaunchedEffect(wanted) {
        if (wanted < 0) return@LaunchedEffect
        if (width.value < 0f) width.snapTo(wanted.toFloat()) else width.animateTo(wanted.toFloat(), d.ResizeSpec)
    }
    fun scale() = shown.value.coerceAtLeast(0f) * (1f + d.BumpScale * bump.value)

    Layout(
        modifier = modifier.clearAndSetSemantics {
            if (visible) {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                } else if (count != null) {
                    this.contentDescription = badgeLabel(count, d.MaxCount)
                }
            }
        },
        content = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glass(appearance = appearance) {
                        corners = GlassCorners(d.Size / 2)
                        scale = scale()
                        tint = colors.containerColor.fade(tintAlpha)
                    }
                    .graphicsLayer {
                        val s = scale()
                        scaleX = s
                        scaleY = s
                        alpha = shown.value.coerceIn(0f, 1f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (count != null) {
                    CompositionLocalProvider(LocalContentColor provides colors.contentColor) {
                        ProvideTextStyle(d.labelStyle) {
                            Text(badgeLabel(label, d.MaxCount), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        },
    ) { (bead), _ ->
        val height = (if (count == null) d.DotSize else d.Size).roundToPx()
        val target = if (count == null) {
            height
        } else {
            maxOf(height, bead.maxIntrinsicWidth(height) + 2 * d.Padding.roundToPx())
        }
        wanted = target
        val now = if (width.value < 0f) target else width.value.roundToInt().coerceAtLeast(height)
        val placeable = bead.measure(Constraints.fixed(now, height))
        layout(now, height) { placeable.place(0, 0) }
    }
}

/** [count], or the most a badge shows and a plus. */
internal fun badgeLabel(count: Int, max: Int): String = if (count > max) "$max+" else count.toString()
