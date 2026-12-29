package dev.supergooey.materialglass.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlin.math.roundToInt

@Immutable
data class GlassChipColors(
    val containerColor: Color,
    val contentColor: Color,
    val selectedContainerColor: Color,
    val selectedContentColor: Color,
    val disabledContainerColor: Color,
    val disabledContentColor: Color,
)

object GlassChipDefaults {
    // M3's chip metrics.
    val Height = 32.dp
    val IconSize = 18.dp
    val LabelPadding = 16.dp
    val IconPadding = 8.dp
    val IconSpacing = 8.dp

    /** The remove button of an input chip, up to the chip's end. */
    val RemoveWidth = 32.dp

    /** Unselected: a pill. */
    val Corner = Height / 2

    /** Selected: squarer, as in the button group. */
    val SelectedCorner = 10.dp

    val MarkWidth = 2.dp

    const val TintAlpha = 0.75f

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Height)

    /** The tick unrolling and the label making room for it. */
    val SelectedSpec: AnimationSpec<Float> = GlassMotion.SelectionResize.spec()

    val labelStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
        selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
        disabledContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassChipColors(
        containerColor = containerColor,
        contentColor = contentColor,
        selectedContainerColor = selectedContainerColor,
        selectedContentColor = selectedContentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )
}

/**
 * A filter that's on or off. Turned on, it squares off and fills with the
 * accent while a tick draws itself in ahead of the label, which slides over
 * for it. With a [leadingIcon] the tick takes the icon's place instead, and
 * the chip keeps its width.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 */
@Composable
fun GlassScope.GlassFilterChip(
    selected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    colors: GlassChipColors = GlassChipDefaults.colors(),
    appearance: GlassAppearance = GlassChipDefaults.Appearance,
    tintAlpha: Float = GlassChipDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    height: Dp = GlassChipDefaults.Height,
    unselectedCorners: GlassCorners = GlassCorners(height / 2),
    selectedCorners: GlassCorners = GlassCorners(GlassChipDefaults.SelectedCorner),
    showCheckmark: Boolean = true,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.dp,
    selectedSpec: AnimationSpec<Float> = GlassChipDefaults.SelectedSpec,
    pressScaleEnabled: Boolean = true,
    trailingBadge: String? = null,
    iconOnly: Boolean = false,
    label: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    ChipCore(
        selected = selected,
        input = Modifier.toggleable(
            value = selected,
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onSelectedChange(it)
            },
        ),
        marked = showCheckmark,
        leadingIcon = leadingIcon,
        onRemove = null,
        removeDescription = null,
        enabled = enabled,
        colors = colors,
        appearance = appearance,
        tintAlpha = tintAlpha,
        interactionSource = interactionSource,
        height = height,
        unselectedCorners = unselectedCorners,
        selectedCorners = selectedCorners,
        borderColor = borderColor,
        borderWidth = borderWidth,
        selectedSpec = selectedSpec,
        pressScaleEnabled = pressScaleEnabled,
        trailingBadge = trailingBadge,
        iconOnly = iconOnly,
        modifier = modifier,
        label = label,
    )
}

/**
 * A small action that comes up in context, such as "Add to calendar".
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 */
@Composable
fun GlassScope.GlassAssistChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    colors: GlassChipColors = GlassChipDefaults.colors(),
    appearance: GlassAppearance = GlassChipDefaults.Appearance,
    tintAlpha: Float = GlassChipDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    label: @Composable () -> Unit,
) = ChipCore(
    selected = false,
    input = Modifier.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
    ),
    marked = false,
    leadingIcon = leadingIcon,
    onRemove = null,
    removeDescription = null,
    enabled = enabled,
    colors = colors,
    appearance = appearance,
    tintAlpha = tintAlpha,
    interactionSource = interactionSource,
    modifier = modifier,
    label = label,
)

/**
 * Something the user entered, such as a recipient, with a cross to take it
 * back out.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 *
 * @param removeDescription what the cross does, for accessibility services.
 */
@Composable
fun GlassScope.GlassInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    removeDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    colors: GlassChipColors = GlassChipDefaults.colors(),
    appearance: GlassAppearance = GlassChipDefaults.Appearance,
    tintAlpha: Float = GlassChipDefaults.TintAlpha,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    label: @Composable () -> Unit,
) = ChipCore(
    selected = selected,
    input = Modifier.selectable(
        selected = selected,
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
    ),
    marked = false,
    leadingIcon = leadingIcon,
    onRemove = onRemove,
    removeDescription = removeDescription,
    enabled = enabled,
    colors = colors,
    appearance = appearance,
    tintAlpha = tintAlpha,
    interactionSource = interactionSource,
    modifier = modifier,
    label = label,
)

private fun lerpCorners(from: GlassCorners, to: GlassCorners, fraction: Float): GlassCorners {
    val t = fraction.coerceIn(0f, 1f)
    return GlassCorners(
        topStart = lerp(from.topStart, to.topStart, t),
        topEnd = lerp(from.topEnd, to.topEnd, t),
        bottomEnd = lerp(from.bottomEnd, to.bottomEnd, t),
        bottomStart = lerp(from.bottomStart, to.bottomStart, t),
    )
}

/** @param marked whether being selected shows a tick. */
@Composable
private fun GlassScope.ChipCore(
    selected: Boolean,
    input: Modifier,
    marked: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    onRemove: (() -> Unit)?,
    removeDescription: String?,
    enabled: Boolean,
    colors: GlassChipColors,
    appearance: GlassAppearance,
    tintAlpha: Float,
    interactionSource: MutableInteractionSource,
    modifier: Modifier,
    height: Dp = GlassChipDefaults.Height,
    unselectedCorners: GlassCorners = GlassCorners(height / 2),
    selectedCorners: GlassCorners = GlassCorners(GlassChipDefaults.SelectedCorner),
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.dp,
    selectedSpec: AnimationSpec<Float> = GlassChipDefaults.SelectedSpec,
    pressScaleEnabled: Boolean = true,
    trailingBadge: String? = null,
    iconOnly: Boolean = false,
    label: @Composable () -> Unit,
) {
    val d = GlassChipDefaults
    val press = rememberPressMotion(interactionSource)
    // 0 = off, 1 = on. The width, corners, tint and tick all follow it.
    val on = remember { Animatable(if (selected) 1f else 0f) }
    LaunchedEffect(selected, selectedSpec) { on.animateTo(if (selected) 1f else 0f, selectedSpec) }
    fun progress() = on.value.coerceIn(0f, 1f)

    val offTint = if (enabled) colors.containerColor.fade(tintAlpha) else colors.disabledContainerColor
    val onTint = if (enabled) colors.selectedContainerColor.fade(tintAlpha) else colors.disabledContainerColor
    val contentColor = when {
        !enabled -> colors.disabledContentColor
        selected -> colors.selectedContentColor
        else -> colors.contentColor
    }
    val hasIcon = !iconOnly && leadingIcon != null
    val hasBadge = !trailingBadge.isNullOrEmpty()
    val drawBorder = borderWidth > 0.dp && borderColor.alpha > 0f
    val layoutDirection = LocalLayoutDirection.current
    val badgeHeight = minOf(18.dp, (height - 10.dp).coerceAtLeast(14.dp))
    val badgeBg = when {
        !enabled -> colors.disabledContentColor.copy(alpha = 0.2f)
        selected -> colors.selectedContentColor.copy(alpha = 0.92f)
        else -> colors.selectedContainerColor.copy(alpha = 0.92f)
    }
    val badgeFg = when {
        !enabled -> colors.disabledContentColor
        selected -> colors.selectedContainerColor
        else -> colors.selectedContentColor
    }
    val borderPath = remember { Path() }

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        ProvideTextStyle(d.labelStyle) {
            Layout(
                modifier = modifier
                    .then(input)
                    .glass(appearance = appearance) {
                        val c = lerpCorners(unselectedCorners, selectedCorners, progress())
                        corners = if (pressScaleEnabled) {
                            GlassCorners(
                                topStart = press.corner(c.topStart, height),
                                topEnd = press.corner(c.topEnd, height),
                                bottomEnd = press.corner(c.bottomEnd, height),
                                bottomStart = press.corner(c.bottomStart, height),
                            )
                        } else {
                            c
                        }
                        scale = if (pressScaleEnabled) press.scale else 1f
                        tint = lerp(offTint, onTint, progress())
                    }
                    .graphicsLayer {
                        val s = if (pressScaleEnabled) press.scale else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind {
                        if (!drawBorder) return@drawBehind
                        val strokePx = borderWidth.toPx()
                        if (strokePx <= 0f) return@drawBehind
                        val c = lerpCorners(unselectedCorners, selectedCorners, progress())
                        fun cornerPx(rest: Dp): Float {
                            val dpVal = if (pressScaleEnabled) press.corner(rest, height) else rest
                            return dpVal.toPx().coerceAtLeast(0f)
                        }
                        val ltr = layoutDirection == LayoutDirection.Ltr
                        val tl = cornerPx(if (ltr) c.topStart else c.topEnd)
                        val tr = cornerPx(if (ltr) c.topEnd else c.topStart)
                        val br = cornerPx(if (ltr) c.bottomEnd else c.bottomStart)
                        val bl = cornerPx(if (ltr) c.bottomStart else c.bottomEnd)
                        val half = strokePx / 2f
                        val maxR = ((minOf(size.width, size.height) - strokePx) / 2f).coerceAtLeast(0f)
                        borderPath.rewind()
                        borderPath.addRoundRect(
                            RoundRect(
                                left = half,
                                top = half,
                                right = (size.width - half).coerceAtLeast(half),
                                bottom = (size.height - half).coerceAtLeast(half),
                                topLeftCornerRadius = CornerRadius(tl.coerceAtMost(maxR)),
                                topRightCornerRadius = CornerRadius(tr.coerceAtMost(maxR)),
                                bottomRightCornerRadius = CornerRadius(br.coerceAtMost(maxR)),
                                bottomLeftCornerRadius = CornerRadius(bl.coerceAtMost(maxR)),
                            ),
                        )
                        drawPath(borderPath, color = borderColor, style = Stroke(width = strokePx))
                    },
                content = {
                    Box(contentAlignment = Alignment.Center) {
                        if (!iconOnly && leadingIcon != null) {
                            Box(
                                modifier = Modifier
                                    .size(d.IconSize)
                                    .graphicsLayer { if (marked) alpha = 1f - GlassMotion.phase(on.value, 0f, 0.5f) },
                                contentAlignment = Alignment.Center,
                            ) { leadingIcon() }
                        }
                        if (!iconOnly && marked) {
                            Box(
                                Modifier
                                    .size(d.IconSize)
                                    .drawBehind {
                                        drawMark(contentColor, d.MarkWidth, dash = 0f, drawn = GlassMotion.phase(on.value, 0.3f, 1f))
                                    },
                            )
                        }
                    }
                    Box(contentAlignment = Alignment.Center) { label() }
                    Box(contentAlignment = Alignment.Center) {
                        if (!trailingBadge.isNullOrEmpty()) {
                            Box(
                                modifier = Modifier
                                    .height(badgeHeight)
                                    .widthIn(min = badgeHeight)
                                    .clip(CircleShape)
                                    .background(badgeBg)
                                    .padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = trailingBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeFg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Box { if (onRemove != null) RemoveButton(onRemove, removeDescription, enabled, contentColor, height) }
                },
            ) { (lead: Measurable, text: Measurable, badge: Measurable, remove: Measurable), constraints ->
                val chipHeightPx = height.roundToPx()
                val leadPlaceable = lead.measure(Constraints())
                val badgeGap = if (hasBadge) 6.dp.roundToPx() else 0
                val badgePlaceable = badge.measure(Constraints(maxHeight = chipHeightPx))
                val removePlaceable = remove.measure(Constraints(maxWidth = d.RemoveWidth.roundToPx(), maxHeight = chipHeightPx))
                if (iconOnly && !hasBadge && onRemove == null) {
                    val textMax = if (constraints.hasBoundedWidth) {
                        minOf(chipHeightPx, constraints.maxWidth)
                    } else {
                        chipHeightPx
                    }
                    val textPlaceable = text.measure(Constraints(maxWidth = textMax, maxHeight = chipHeightPx))
                    val width = chipHeightPx.coerceIn(constraints.minWidth, constraints.maxWidth)
                    layout(width, chipHeightPx) {
                        textPlaceable.placeRelative(
                            ((width - textPlaceable.width) / 2f).roundToInt(),
                            ((chipHeightPx - textPlaceable.height) / 2f).roundToInt(),
                        )
                    }
                } else {
                    // How much room there is for something ahead of the label, 0 to 1.
                    val room = if (hasIcon) 1f else if (!iconOnly && marked) on.value else 0f
                    val textStart = if (iconOnly) {
                        10.dp.roundToPx()
                    } else {
                        lerp(
                            d.LabelPadding.toPx(),
                            d.IconPadding.toPx() + d.IconSize.toPx() + d.IconSpacing.toPx(),
                            room,
                        ).roundToInt().coerceAtLeast(0)
                    }
                    val endPad = when {
                        onRemove != null -> d.RemoveWidth.roundToPx()
                        hasBadge -> 8.dp.roundToPx()
                        hasIcon -> 12.dp.roundToPx()
                        else -> d.LabelPadding.roundToPx()
                    }
                    val badgeReserve = if (hasBadge) badgeGap + badgePlaceable.width else 0
                    val textMax = if (constraints.hasBoundedWidth) {
                        (constraints.maxWidth - textStart - badgeReserve - endPad).coerceAtLeast(0)
                    } else {
                        Constraints.Infinity
                    }
                    val textPlaceable = text.measure(Constraints(maxWidth = textMax, maxHeight = chipHeightPx))
                    val width = (textStart + textPlaceable.width + badgeReserve + endPad).coerceIn(constraints.minWidth, constraints.maxWidth)
                    layout(width, chipHeightPx) {
                        if (!iconOnly) {
                            leadPlaceable.placeRelative(
                                d.IconPadding.roundToPx(),
                                ((chipHeightPx - leadPlaceable.height) / 2f).roundToInt(),
                            )
                        }
                        textPlaceable.placeRelative(
                            textStart,
                            ((chipHeightPx - textPlaceable.height) / 2f).roundToInt(),
                        )
                        if (hasBadge) {
                            badgePlaceable.placeRelative(
                                width - endPad - badgePlaceable.width,
                                ((chipHeightPx - badgePlaceable.height) / 2f).roundToInt(),
                            )
                        }
                        removePlaceable.placeRelative(
                            width - removePlaceable.width,
                            ((chipHeightPx - removePlaceable.height) / 2f).roundToInt(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoveButton(
    onRemove: () -> Unit,
    description: String?,
    enabled: Boolean,
    color: Color,
    height: Dp = GlassChipDefaults.Height,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberPressMotion(interactionSource)
    Box(
        modifier = Modifier
            .size(GlassChipDefaults.RemoveWidth, height)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onRemove,
            )
            .semantics { if (description != null) contentDescription = description },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawCross(color, GlassChipDefaults.MarkWidth, GlassChipDefaults.IconSize * 0.5f, press.scale) },
        )
    }
}

/** A cross [side] wide in the middle of the node. */
internal fun DrawScope.drawCross(
    color: Color,
    width: Dp,
    side: Dp,
    scale: Float = 1f,
) {
    val half = side.toPx() / 2f * scale
    val a = Offset(half, half)
    val b = Offset(half, -half)
    drawLine(color, center - a, center + a, width.toPx(), StrokeCap.Round)
    drawLine(color, center - b, center + b, width.toPx(), StrokeCap.Round)
}
