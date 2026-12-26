package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassGroup
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class GlassSnackbarColors(
    val containerColor: Color,
    val contentColor: Color,
    val actionContainerColor: Color,
    val actionContentColor: Color,
)

object GlassSnackbarDefaults {
    /** One line; a longer message makes it taller. */
    val MinHeight = 48.dp
    val MaxWidth = 560.dp

    /** Half of [MinHeight], so one line is a pill. */
    val Corner = 24.dp

    val HorizontalPadding = 20.dp
    val VerticalPadding = 12.dp
    val ActionPadding = 18.dp

    /** Between the message and its action. */
    val Gap = 6.dp

    /** How far below its place it starts. */
    val RiseDistance = 72.dp

    /** The fraction of its way in that it's a bead, before it unrolls. */
    const val UnrollDelay = 0.35f

    /** How long after the message its action sets off; going away, it's first by as much. */
    const val BudDelayMillis = 120L

    /** More than a button's: a message has to be readable over anything. */
    const val TintAlpha = 0.85f

    val TravelMergeRadius = 40.dp

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(MinHeight)

    val ShowSpec: AnimationSpec<Float> = GlassMotion.QuickExpand.spec()
    val HideSpec: AnimationSpec<Float> = GlassMotion.QuickCollapse.spec()

    val messageStyle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyMedium

    val actionStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        actionContainerColor: Color = MaterialTheme.colorScheme.primary,
        actionContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    ) = GlassSnackbarColors(containerColor, contentColor, actionContainerColor, actionContentColor)
}

/**
 * Shows what [hostState] has to say as glass, one message at a time, for as
 * long as M3's snackbar would (longer if the user's accessibility settings
 * ask for it). Put it where the snackbar goes, inside the [GlassScope], and
 * call `hostState.showSnackbar(...)` as always.
 *
 * A bead comes up from below and unrolls into the message, and its action
 * buds off the end of it. It leaves the same way.
 *
 * Needs a [GlassScope]: in an inline one the pieces wouldn't blob.
 */
@Composable
fun GlassScope.GlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    colors: GlassSnackbarColors = GlassSnackbarDefaults.colors(),
    appearance: GlassAppearance = GlassSnackbarDefaults.Appearance,
    tintAlpha: Float = GlassSnackbarDefaults.TintAlpha,
) {
    val motion = remember { SnackbarMotion() }
    // Outlives the host's own, to leave with its text still in it.
    var shown by remember { mutableStateOf<SnackbarData?>(null) }
    LaunchedEffect(hostState) {
        snapshotFlow { hostState.currentSnackbarData }.collectLatest { next ->
            // Turned around wherever it is, if it was still on its way in.
            if (shown != null) motion.hide()
            shown = next
            if (next != null) motion.show()
        }
    }
    val current = hostState.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        delay(snackbarMillis(current.visuals.duration, current.visuals.actionLabel != null, accessibility))
        current.dismiss()
    }
    shown?.let { data ->
        SnackbarPieces(
            message = data.visuals.message,
            actionLabel = data.visuals.actionLabel,
            onAction = data::performAction,
            onDismiss = data::dismiss,
            motion = motion,
            colors = colors,
            appearance = appearance,
            tintAlpha = tintAlpha,
            modifier = modifier,
        )
    }
}

/**
 * [GlassSnackbarHost]'s snackbar without the queue and the timing: it comes
 * and goes with [visible].
 *
 * @param onDismiss offered to accessibility services as an action.
 */
@Composable
fun GlassScope.GlassSnackbar(
    visible: Boolean,
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    colors: GlassSnackbarColors = GlassSnackbarDefaults.colors(),
    appearance: GlassAppearance = GlassSnackbarDefaults.Appearance,
    tintAlpha: Float = GlassSnackbarDefaults.TintAlpha,
) {
    val motion = remember { SnackbarMotion() }
    var composed by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            composed = true
            motion.show()
        } else if (composed) {
            motion.hide()
            composed = false
        }
    }
    if (composed) {
        SnackbarPieces(message, actionLabel, onAction, onDismiss, motion, colors, appearance, tintAlpha, modifier)
    }
}

/** The message's way in, and its action's way out of it. */
@Stable
private class SnackbarMotion {
    val message = Animatable(0f)
    val action = Animatable(0f)

    /** The message's size once it's all there, from the last layout. Plain state: the message's own layout reads it right after. */
    var fullWidth = 0
    var fullHeight = 0

    suspend fun show() = coroutineScope {
        val d = GlassSnackbarDefaults
        launch { message.animateTo(1f, d.ShowSpec) }
        launch {
            delay(d.BudDelayMillis)
            action.animateTo(1f, d.ShowSpec)
        }
        Unit
    }

    suspend fun hide() = coroutineScope {
        val d = GlassSnackbarDefaults
        launch { action.animateTo(0f, d.HideSpec) }
        launch {
            delay(d.BudDelayMillis)
            message.animateTo(0f, d.HideSpec)
        }
        Unit
    }
}

@Composable
private fun GlassScope.SnackbarPieces(
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    motion: SnackbarMotion,
    colors: GlassSnackbarColors,
    appearance: GlassAppearance,
    tintAlpha: Float,
    modifier: Modifier,
) {
    val d = GlassSnackbarDefaults
    val group = remember { GlassGroup(0.dp) }
    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    fun reach() = d.TravelMergeRadius * GlassMotion.bell(motion.action.value)
    Layout(
        modifier = modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            dismiss {
                onDismiss()
                true
            }
        },
        content = {
            // First, so the message slides over it.
            Box(
                modifier = Modifier
                    .glass(group = group, appearance = appearance) {
                        corners = GlassCorners(press.corner(d.Corner, d.MinHeight))
                        scale = if (actionLabel == null) 0f else (1f - GlassMotion.shrink(motion.action.value)) * press.scale
                        tint = colors.actionContainerColor.fade(tintAlpha)
                        mergeRadius = reach()
                    }
                    .graphicsLayer {
                        alpha = GlassMotion.contentAlpha(motion.action.value)
                        scaleX = press.scale
                        scaleY = press.scale
                    }
                    .clickable(
                        interactionSource = source,
                        indication = null,
                        enabled = actionLabel != null,
                        role = Role.Button,
                        onClick = onAction,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (actionLabel != null) {
                    CompositionLocalProvider(LocalContentColor provides colors.actionContentColor) {
                        ProvideTextStyle(d.actionStyle) {
                            Text(actionLabel, Modifier.padding(horizontal = d.ActionPadding), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            Box(
                Modifier.glass(group = group, appearance = appearance) {
                    corners = GlassCorners(d.Corner)
                    // Only while it's a bead: a whole message never shrinks.
                    scale = 1f - GlassMotion.shrink(motion.message.value, 1f - d.UnrollDelay)
                    tint = colors.containerColor.fade(tintAlpha)
                    mergeRadius = reach()
                },
            ) {
                // Measured at its full width whatever the glass is at, and clipped to it.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            shape = RoundedCornerShape(d.Corner)
                            clip = true
                            alpha = GlassMotion.phase(motion.message.value, 0.6f, 1f)
                        },
                ) {
                    CompositionLocalProvider(LocalContentColor provides colors.contentColor) {
                        ProvideTextStyle(d.messageStyle) {
                            CenteredAtFullSize(motion) {
                                Text(message, Modifier.padding(d.HorizontalPadding, d.VerticalPadding))
                            }
                        }
                    }
                }
            }
        },
    ) { (action, bar), constraints ->
        val minHeight = d.MinHeight.roundToPx()
        val gap = d.Gap.roundToPx()
        val max = minOf(constraints.maxWidth, d.MaxWidth.roundToPx())
        val actionWidth = if (actionLabel == null) 0 else maxOf(action.maxIntrinsicWidth(minHeight), minHeight).coerceAtMost(max / 2)
        val taken = if (actionLabel == null) 0 else actionWidth + gap
        val barWidth = bar.maxIntrinsicWidth(Constraints.Infinity).coerceIn(minHeight, maxOf(max - taken, minHeight))
        val barHeight = maxOf(bar.minIntrinsicHeight(barWidth), minHeight)
        motion.fullWidth = barWidth
        motion.fullHeight = barHeight

        val total = barWidth + taken
        val m = motion.message.value
        val open = unroll(m, d.UnrollDelay)
        // Unrolls from its middle; a tall one also gets its height.
        val half = lerp(minHeight.toFloat(), barWidth.toFloat(), open) / 2f
        val left = (barWidth / 2f - half).roundToInt()
        val right = (barWidth / 2f + half).roundToInt()
        val height = lerp(minHeight.toFloat(), barHeight.toFloat(), open).roundToInt()
        val barPlaceable = bar.measure(Constraints.fixed((right - left).coerceAtLeast(0), height.coerceAtLeast(0)))
        val actionPlaceable = action.measure(Constraints.fixed(actionWidth, minHeight))
        val actionX = lerp((right - actionWidth).toFloat(), (total - actionWidth).toFloat(), motion.action.value).roundToInt()
        val rise = (d.RiseDistance.toPx() * (1f - m)).roundToInt()
        layout(total, barHeight) {
            actionPlaceable.placeRelative(actionX, rise + (barHeight - minHeight) / 2)
            barPlaceable.placeRelative(left, rise + (barHeight - height) / 2)
        }
    }
}

/** [content] at the message's full size, centered in however much glass there is so far. */
@Composable
private fun CenteredAtFullSize(motion: SnackbarMotion, content: @Composable () -> Unit) {
    Layout(content = { Box(contentAlignment = Alignment.CenterStart) { content() } }) { (measurable), constraints ->
        // While it's asked for its own size (by intrinsics) there is no full size yet.
        val placeable = if (motion.fullWidth > 0 && constraints.hasFixedWidth) {
            measurable.measure(Constraints.fixed(motion.fullWidth, motion.fullHeight))
        } else {
            measurable.measure(constraints)
        }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height
        layout(width, height) { placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2) }
    }
}

/** M3's snackbar durations, stretched to what the user's accessibility settings ask for. */
private fun snackbarMillis(duration: SnackbarDuration, hasAction: Boolean, accessibility: AccessibilityManager?): Long {
    val base = when (duration) {
        SnackbarDuration.Indefinite -> Long.MAX_VALUE
        SnackbarDuration.Long -> 10_000L
        SnackbarDuration.Short -> 4_000L
    }
    return accessibility?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = base,
        containsIcons = true,
        containsText = true,
        containsControls = hasAction,
    ) ?: base
}
