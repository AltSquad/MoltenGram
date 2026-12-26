package dev.supergooey.materialglass.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassGroup
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Immutable
data class GlassSearchBarColors(
    val containerColor: Color,
    val contentColor: Color,
    val placeholderColor: Color,
    val cursorColor: Color,
    val closeContainerColor: Color,
    val closeContentColor: Color,
)

object GlassSearchBarDefaults {
    val Height = 56.dp
    val IconSize = 24.dp
    val CloseSize = 56.dp

    /** Between the field and its close button. */
    val Gap = 8.dp

    /** The close button's cross. */
    val CrossSize = 13.dp
    val CrossWidth = 2.dp

    /** The field's tint: a bit more than a button's, for text to be read on. */
    const val TintAlpha = 0.8f

    /** How long after the field the close button sets off; going back, it's first by as much. */
    const val BudDelayMillis = 90L

    /** The fraction of unrolling after which the text fades in. */
    const val TextDelay = 0.5f

    val TravelMergeRadius = 40.dp

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Height)

    val ExpandSpec: AnimationSpec<Float> = GlassMotion.QuickExpand.spec()
    val CollapseSpec: AnimationSpec<Float> = GlassMotion.QuickCollapse.spec()

    val textStyle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyLarge

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        placeholderColor: Color = contentColor.copy(alpha = 0.7f),
        cursorColor: Color = MaterialTheme.colorScheme.primary,
        closeContainerColor: Color = MaterialTheme.colorScheme.primary,
        closeContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    ) = GlassSearchBarColors(
        containerColor = containerColor,
        contentColor = contentColor,
        placeholderColor = placeholderColor,
        cursorColor = cursorColor,
        closeContainerColor = closeContainerColor,
        closeContentColor = closeContentColor,
    )
}

/**
 * A search button that unrolls into a field. The round button stretches
 * across the width it's given, and a close button buds off the end of it,
 * bridged to it on the way out and on its own once it's there. Closing runs
 * it back: the bead slides in, then the field rolls up.
 *
 * It lays out at its full width from the start, with the button at [anchor],
 * so nothing around it moves; what it doesn't cover yet lets touches through.
 * It takes the focus (and brings up the keyboard) as it opens, and back
 * closes it.
 *
 * Needs a [GlassScope]: in an inline one the pieces wouldn't blob.
 *
 * @param state the text. It's kept when the bar closes; clear it in
 * [onExpandedChange] if it shouldn't be.
 * @param onSearch the keyboard's search key.
 * @param openDescription what the button does, for accessibility services;
 * likewise [closeDescription].
 * @param anchor which end the button is at: [Alignment.Start] or
 * [Alignment.End].
 */
@Composable
fun GlassScope.GlassSearchBar(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    state: TextFieldState,
    openDescription: String,
    closeDescription: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    onSearch: (String) -> Unit = {},
    anchor: Alignment.Horizontal = Alignment.End,
    colors: GlassSearchBarColors = GlassSearchBarDefaults.colors(),
    appearance: GlassAppearance = GlassSearchBarDefaults.Appearance,
    tintAlpha: Float = GlassSearchBarDefaults.TintAlpha,
    icon: @Composable () -> Unit,
) {
    val d = GlassSearchBarDefaults
    val group = remember { GlassGroup(0.dp) }
    // 0 = a button, 1 = a field.
    val field = remember { Animatable(if (expanded) 1f else 0f) }
    // 0 = tucked in the field's end, 1 = out.
    val bud = remember { Animatable(if (expanded) 1f else 0f) }
    LaunchedEffect(expanded) {
        val spec = if (expanded) d.ExpandSpec else d.CollapseSpec
        val target = if (expanded) 1f else 0f
        launch {
            if (!expanded) delay(d.BudDelayMillis)
            field.animateTo(target, spec)
        }
        launch {
            if (expanded) delay(d.BudDelayMillis)
            bud.animateTo(target, spec)
        }
    }
    val unrolled by remember { derivedStateOf { field.value > 0.001f } }
    val focus = remember { FocusRequester() }
    // Not when it starts out open: only opening it asks for the keyboard.
    val wasExpanded = remember { booleanArrayOf(expanded) }
    LaunchedEffect(expanded) {
        if (expanded && !wasExpanded[0]) focus.requestFocus()
        wasExpanded[0] = expanded
    }
    BackHandler(enabled = expanded) { onExpandedChange(false) }

    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    // A press is the button's; it's gone by the time there's a field.
    fun pressed() = 1f + (press.scale - 1f) * (1f - field.value.coerceIn(0f, 1f))
    val closeSource = remember { MutableInteractionSource() }
    val closePress = rememberPressMotion(closeSource)

    Layout(
        modifier = modifier,
        content = {
            // The close button is first, so the field slides over it.
            Box(
                Modifier
                    .glass(group = group, appearance = appearance) {
                        corners = GlassCorners(closePress.corner(d.CloseSize / 2, d.CloseSize))
                        scale = (1f - GlassMotion.shrink(bud.value)) * closePress.scale
                        tint = colors.closeContainerColor.fade(tintAlpha)
                        mergeRadius = d.TravelMergeRadius * GlassMotion.bell(bud.value)
                    }
                    .then(
                        if (!expanded) Modifier else Modifier
                            .clickable(
                                interactionSource = closeSource,
                                indication = null,
                                role = Role.Button,
                                onClick = { onExpandedChange(false) },
                            )
                            .semantics { contentDescription = closeDescription },
                    )
                    .graphicsLayer { alpha = GlassMotion.contentAlpha(bud.value) }
                    .drawBehind { drawCross(colors.closeContentColor, d.CrossWidth, d.CrossSize, closePress.scale) },
            )
            Box(
                modifier = Modifier
                    .glass(group = group, appearance = appearance) {
                        corners = GlassCorners(
                            lerp(
                                press.corner(d.Height / 2, d.Height),
                                d.Height / 2,
                                field.value.coerceIn(0f, 1f),
                            ),
                        )
                        scale = pressed()
                        tint = colors.containerColor.fade(tintAlpha)
                        mergeRadius = d.TravelMergeRadius * GlassMotion.bell(bud.value)
                    }
                    .then(
                        if (expanded) Modifier else Modifier
                            .clickable(
                                interactionSource = source,
                                indication = null,
                                role = Role.Button,
                                onClick = { onExpandedChange(true) },
                            )
                            .semantics { contentDescription = openDescription },
                    ),
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.contentColor) {
                    Layout(
                        modifier = Modifier.fillMaxSize(),
                        content = {
                            Box(
                                modifier = Modifier
                                    .size(d.IconSize)
                                    .graphicsLayer {
                                        scaleX = pressed()
                                        scaleY = pressed()
                                    },
                                contentAlignment = Alignment.Center,
                            ) { icon() }
                            if (expanded || unrolled) {
                                SearchField(
                                    state = state,
                                    placeholder = placeholder,
                                    enabled = expanded,
                                    colors = colors,
                                    onSearch = onSearch,
                                    modifier = Modifier
                                        .focusRequester(focus)
                                        .graphicsLayer { alpha = GlassMotion.phase(field.value, d.TextDelay, 1f) },
                                )
                            }
                        },
                    ) { measurables, constraints ->
                        val slot = d.Height.roundToPx()
                        val iconPlaceable = measurables[0].measure(Constraints())
                        val end = (slot - iconPlaceable.width) / 2
                        val text = measurables.getOrNull(1)
                            ?.measure(Constraints(maxWidth = (constraints.maxWidth - slot - end).coerceAtLeast(0), maxHeight = slot))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            iconPlaceable.placeRelative((slot - iconPlaceable.width) / 2, (slot - iconPlaceable.height) / 2)
                            text?.placeRelative(slot, (slot - text.height) / 2)
                        }
                    }
                }
            }
        },
    ) { (close, bar), constraints ->
        val side = d.Height.toPx()
        val closeSide = d.CloseSize.toPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(constraints.minWidth, 320.dp.roundToPx())
        val full = width - closeSide - d.Gap.toPx()
        val home = anchor.align(d.Height.roundToPx(), width, LayoutDirection.Ltr).toFloat()
        // Each edge from the button to the field.
        val left = lerp(home, 0f, field.value)
        val right = lerp(home + side, full, field.value)
        val x = left.roundToInt()
        val barPlaceable = bar.measure(Constraints.fixed((right.roundToInt() - x).coerceAtLeast(d.Height.roundToPx() / 2), side.roundToInt()))
        // Out of the field's end, wherever that is right now.
        val closeX = lerp(right - closeSide, width - closeSide, bud.value).roundToInt()
        val closePlaceable = close.measure(Constraints.fixed(closeSide.roundToInt(), closeSide.roundToInt()))
        layout(width, side.roundToInt()) {
            closePlaceable.placeRelative(closeX, ((side - closeSide) / 2f).roundToInt())
            barPlaceable.placeRelative(x, 0)
        }
    }
}

@Composable
private fun SearchField(
    state: TextFieldState,
    placeholder: String,
    enabled: Boolean,
    colors: GlassSearchBarColors,
    onSearch: (String) -> Unit,
    modifier: Modifier,
) {
    val style = GlassSearchBarDefaults.textStyle.copy(color = colors.contentColor)
    BasicTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .semantics { if (placeholder.isNotEmpty()) contentDescription = placeholder },
        enabled = enabled,
        textStyle = style,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = KeyboardActionHandler { onSearch(state.text.toString()) },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.cursorColor),
        decorator = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style, color = colors.placeholderColor, maxLines = 1)
                }
                field()
            }
        },
    )
}
