package dev.supergooey.materialglass.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope

@Immutable
data class GlassButtonColors(
    val containerColor: Color,
    val contentColor: Color,
    val disabledContainerColor: Color,
    val disabledContentColor: Color,
)

object GlassButtonDefaults {
    const val TintAlpha = GlassSplitButtonDefaults.TintAlpha

    /** M3's minimum button width. */
    val MinWidth = 58.dp

    fun appearance(size: GlassButtonSize): GlassAppearance = GlassSplitButtonDefaults.appearance(size)

    /** The split button's outer padding, on both sides. */
    fun contentPadding(size: GlassButtonSize) = PaddingValues(horizontal = size.leadingStartPadding)

    /** The quiet one, on primaryContainer: the default, as for the icon button. */
    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        disabledContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassButtonColors(containerColor, contentColor, disabledContainerColor, disabledContentColor)

    /** The one that matters most on a screen, on the accent. */
    @Composable
    fun accentColors() = colors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )
}

/**
 * A plain glass button, with a label, an icon or both, in the five sizes of
 * the split button and the icon button. A pill at rest that presses as every
 * glass piece does ([PressShape]), on the same calm springs as those two.
 * The growth is drawn, not laid out, so it never moves anything around it.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 *
 * @param icon goes before the label, at the size's icon size.
 */
@Composable
fun GlassScope.GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: GlassButtonSize = GlassButtonSize.Medium,
    enabled: Boolean = true,
    colors: GlassButtonColors = GlassButtonDefaults.colors(),
    tintAlpha: Float = GlassButtonDefaults.TintAlpha,
    appearance: GlassAppearance = GlassButtonDefaults.appearance(size),
    contentPadding: PaddingValues = GlassButtonDefaults.contentPadding(size),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    icon: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val press = rememberPressMotion(
        interactionSource = interactionSource,
        pressSpec = GlassSplitButtonDefaults.MotionScheme.slowSpatialSpec(),
        squishSpec = GlassSplitButtonDefaults.MotionScheme.fastSpatialSpec(),
    )
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                // No ripple: the glass's own press response is the indication.
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .height(size.height)
            .defaultMinSize(minWidth = maxOf(GlassButtonDefaults.MinWidth, size.height))
            .glass(appearance = appearance) {
                corners = GlassCorners(press.corner(size.height / 2, size.height))
                scale = press.scale
                tint = if (enabled) colors.containerColor.fade(tintAlpha) else colors.disabledContainerColor
            },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) colors.contentColor else colors.disabledContentColor,
        ) {
            ProvideTextStyle(GlassSplitButtonDefaults.labelStyle(size)) {
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = press.scale
                            scaleY = press.scale
                        }
                        .padding(contentPadding),
                    horizontalArrangement = Arrangement.spacedBy(size.iconLabelSpacing, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (icon != null) {
                        Box(Modifier.size(size.leadingIconSize), contentAlignment = Alignment.Center) { icon() }
                    }
                    content()
                }
            }
        }
    }
}
