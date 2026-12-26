package dev.supergooey.materialglass.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One row of a [GlassMenu].
 *
 * @param icon 24dp, before the text. Give every item one or none.
 */
@Immutable
class GlassMenuItem(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val icon: (@Composable () -> Unit)? = null,
)

/** Which side of its button a [GlassMenu] comes out of. */
enum class GlassMenuDirection {
    /** Down if it fits there or there's more room there, otherwise up. */
    Auto,
    Down,
    Up,
}

@Immutable
data class GlassMenuColors(
    val buttonColor: Color,
    val buttonContentColor: Color,
    val openButtonColor: Color,
    val openButtonContentColor: Color,
    val panelColor: Color,
    val itemContentColor: Color,
    val highlightColor: Color,
    val disabledItemContentColor: Color,
)

object GlassMenuDefaults {
    val ButtonSize = GlassButtonSize.Medium

    /** Between the button and the panel. */
    val Gap = 8.dp

    val PanelCorner = 24.dp
    val PanelPadding = 6.dp

    // M3's menu metrics.
    val ItemHeight = 48.dp
    val ItemPadding = 14.dp
    val ItemIconSize = 24.dp
    val ItemIconSpacing = 12.dp
    val MinWidth = 140.dp
    val MaxWidth = 280.dp

    /** Inside the panel's corner by its padding, so the two curves are concentric. */
    val HighlightCorner = PanelCorner - PanelPadding

    const val ButtonTintAlpha = 0.75f

    /** More than the button's: the items have to be readable over anything. */
    const val PanelTintAlpha = 0.85f

    /** The fraction of the way out that the panel is a bead, before it unrolls. */
    const val UnrollDelay = 0.4f

    /** How far apart consecutive items fade in, as a fraction of unrolling. */
    const val ItemStagger = 0.08f

    val TravelMergeRadius = 40.dp

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.appearance(ButtonSize)

    val ExpandSpec: AnimationSpec<Float> = GlassMotion.QuickExpand.spec()
    val CollapseSpec: AnimationSpec<Float> = GlassMotion.QuickCollapse.spec()

    /** The highlight's front edge under a sweeping finger, and its back edge. */
    val LeadingSpec: AnimationSpec<Float> = GlassMotion.SelectionLeading.spec()
    val TrailingSpec: AnimationSpec<Float> = GlassMotion.SelectionTrailing.spec()

    val itemStyle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyLarge

    @Composable
    fun colors(
        buttonColor: Color = MaterialTheme.colorScheme.primaryContainer,
        buttonContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        openButtonColor: Color = MaterialTheme.colorScheme.primary,
        openButtonContentColor: Color = MaterialTheme.colorScheme.onPrimary,
        panelColor: Color = MaterialTheme.colorScheme.primaryContainer,
        itemContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        highlightColor: Color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
        disabledItemContentColor: Color = itemContentColor.copy(alpha = DisabledContentAlpha),
    ) = GlassMenuColors(
        buttonColor = buttonColor,
        buttonContentColor = buttonContentColor,
        openButtonColor = openButtonColor,
        openButtonContentColor = openButtonContentColor,
        panelColor = panelColor,
        itemContentColor = itemContentColor,
        highlightColor = highlightColor,
        disabledItemContentColor = disabledItemContentColor,
    )
}

/**
 * A round glass button with a menu in it. Opened, a bead drops out of the
 * button, bridged to it until it's clear, and unrolls into a panel of
 * [items]; closed, the panel rolls up and goes back in.
 *
 * Tap an item, or slide a finger over the panel: a highlight keeps up, front
 * edge first, with a tick for each item, and letting go picks the one under
 * it. A tap anywhere else or going back closes it.
 *
 * It isn't a popup window, because glass can only blob with (and refract)
 * what's in its own [GlassScope]. So:
 * - It takes the space of its button only; the panel lies over whatever is
 *   next to it. Don't put it in anything that clips.
 * - Put it after what it should cover in the [GlassScope]: later siblings
 *   get their touches first.
 * - It needs a [GlassScope], not an inline one.
 *
 * The panel opens toward the middle of the screen.
 *
 * @param contentDescription what the button is, for accessibility services.
 * @param openDescription and [closedDescription], its state.
 * @param icon the button's.
 */
@Composable
fun GlassScope.GlassMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<GlassMenuItem>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    openDescription: String = "Expanded",
    closedDescription: String = "Collapsed",
    direction: GlassMenuDirection = GlassMenuDirection.Auto,
    size: GlassButtonSize = GlassMenuDefaults.ButtonSize,
    colors: GlassMenuColors = GlassMenuDefaults.colors(),
    appearance: GlassAppearance = GlassMenuDefaults.Appearance,
    buttonTintAlpha: Float = GlassMenuDefaults.ButtonTintAlpha,
    panelTintAlpha: Float = GlassMenuDefaults.PanelTintAlpha,
    icon: @Composable () -> Unit,
) {
    val d = GlassMenuDefaults
    val group = remember { GlassGroup(0.dp) }
    // 0 = in the button, 1 = open.
    val out = remember { Animatable(if (expanded) 1f else 0f) }
    LaunchedEffect(expanded) {
        out.animateTo(if (expanded) 1f else 0f, if (expanded) d.ExpandSpec else d.CollapseSpec)
    }
    val showing by remember { derivedStateOf { out.value > 0.001f } }
    BackHandler(enabled = expanded) { onExpandedChange(false) }

    val source = remember { MutableInteractionSource() }
    val press = rememberPressMotion(source)
    val place = remember { MenuPlace() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Layout(
        modifier = modifier.onGloballyPositioned { place.update(it) },
        content = {
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = source,
                        indication = null,
                        role = Role.Button,
                        onClick = { onExpandedChange(!expanded) },
                    )
                    .semantics {
                        this.contentDescription = contentDescription
                        stateDescription = if (expanded) openDescription else closedDescription
                    }
                    .glass(group = group, appearance = appearance) {
                        corners = GlassCorners(press.corner(size.height / 2, size.height))
                        scale = press.scale
                        tint = lerp(
                            colors.buttonColor.fade(buttonTintAlpha),
                            colors.openButtonColor.fade(buttonTintAlpha),
                            out.value.coerceIn(0f, 1f),
                        )
                        mergeRadius = d.TravelMergeRadius * GlassMotion.bell(out.value)
                    },
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides if (expanded) colors.openButtonContentColor else colors.buttonContentColor,
                ) {
                    Box(
                        modifier = Modifier
                            .size(size.iconButtonIconSize)
                            .graphicsLayer {
                                scaleX = press.scale
                                scaleY = press.scale
                            },
                        contentAlignment = Alignment.Center,
                    ) { icon() }
                }
            }
            if (expanded || showing) {
                // Everything else on the screen: a tap there closes the menu and does nothing more.
                Box(
                    if (!expanded) Modifier else Modifier.pointerInput(Unit) {
                        detectTapGestures { onExpandedChange(false) }
                    },
                )
                Box(
                    Modifier
                        .semantics {
                            isTraversalGroup = true
                            paneTitle = contentDescription
                        }
                        .glass(group = group, appearance = appearance) {
                            val open = unroll(out.value, d.UnrollDelay).coerceAtMost(1f)
                            corners = GlassCorners(lerp(size.height / 2, d.PanelCorner, open))
                            // Shrinks only as a bead, on its way back in.
                            scale = 1f - GlassMotion.shrink(out.value, 1f - d.UnrollDelay)
                            tint = colors.panelColor.fade(panelTintAlpha)
                            mergeRadius = d.TravelMergeRadius * GlassMotion.bell(out.value)
                        }
                        .then(if (expanded) Modifier else Modifier.clearAndSetSemantics { }),
                ) {
                    MenuItems(items, expanded, colors, { out.value }, place) {
                        onExpandedChange(false)
                        it.onClick()
                    }
                }
            }
        },
    ) { measurables, _ ->
        val side = size.height.roundToPx()
        val button = measurables[0].measure(Constraints.fixed(side, side))
        val catcher = measurables.getOrNull(1)?.measure(
            Constraints.fixed(place.rootWidth.coerceAtLeast(0), place.rootHeight.coerceAtLeast(0)),
        )
        val panel = measurables.getOrNull(2)
        layout(side, side) {
            button.place(0, 0)
            // Over the button too: a tap on that would close the menu as well.
            catcher?.place(-place.left, -place.top)
            if (panel != null) {
                val width = panel.maxIntrinsicWidth(Constraints.Infinity).coerceIn(d.MinWidth.roundToPx(), d.MaxWidth.roundToPx())
                val height = (d.ItemHeight.toPx() * items.size + 2 * d.PanelPadding.toPx()).roundToInt()
                val gap = d.Gap.toPx()
                place.panelWidth = width
                place.panelHeight = height
                val down = when (direction) {
                    GlassMenuDirection.Down -> true
                    GlassMenuDirection.Up -> false
                    GlassMenuDirection.Auto -> place.opensDown(side, height + gap)
                }
                place.down = down
                // Lines up with the button's far side when that's nearer the screen's edge.
                val toLeft = place.nearerRight(side, rtl)
                val e = out.value
                val open = unroll(e, d.UnrollDelay)
                val w = lerp(side.toFloat(), width.toFloat(), open)
                val h = lerp(side.toFloat(), height.toFloat(), open)
                // From on the button to a gap past it.
                val travel = (side + gap) * e
                val near = if (down) travel else side - travel
                val top = (if (down) near else near - h).roundToInt()
                val bottom = (if (down) near + h else near).roundToInt()
                val left = (if (toLeft) side - w else 0f).roundToInt()
                val right = (if (toLeft) side.toFloat() else w).roundToInt()
                place.toLeft = toLeft
                panel.measure(Constraints.fixed((right - left).coerceAtLeast(0), (bottom - top).coerceAtLeast(0))).place(left, top)
            }
        }
    }
}

/** Where the menu's button is on the screen, and how its panel lies from it. */
private class MenuPlace {
    var left by mutableIntStateOf(0)
    var top by mutableIntStateOf(0)
    var rootWidth by mutableIntStateOf(0)
    var rootHeight by mutableIntStateOf(0)

    // Set by the menu's layout for the panel's, right after.
    var panelWidth = 0
    var panelHeight = 0
    var down = true
    var toLeft = false

    fun update(coordinates: LayoutCoordinates) {
        val bounds = coordinates.boundsInRoot()
        val root = coordinates.findRootCoordinates().size
        left = bounds.left.roundToInt()
        top = bounds.top.roundToInt()
        rootWidth = root.width
        rootHeight = root.height
    }

    fun opensDown(side: Int, needed: Float): Boolean {
        val below = rootHeight - (top + side)
        return below >= needed || below >= top
    }

    fun nearerRight(side: Int, rtl: Boolean): Boolean {
        val center = 2 * left + side
        return if (center == rootWidth) rtl else center > rootWidth
    }
}

/**
 * The panel's rows, laid out once at their full size and shown through
 * however much of the panel there is, from the corner it unrolls from.
 */
@Composable
private fun MenuItems(
    items: List<GlassMenuItem>,
    expanded: Boolean,
    colors: GlassMenuColors,
    out: () -> Float,
    place: MenuPlace,
    onPick: (GlassMenuItem) -> Unit,
) {
    val d = GlassMenuDefaults
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentItems by rememberUpdatedState(items)
    val currentOnPick by rememberUpdatedState(onPick)
    val highlight = remember { TravelEdges(0f) }
    val lit = remember { Animatable(0f) }
    var sweeping by remember { mutableStateOf(false) }

    Layout(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                shape = RoundedCornerShape(d.PanelCorner)
                clip = true
            }
            .then(
                if (!expanded) Modifier else Modifier.pointerInput(items.size) {
                    detectSweep(
                        itemAt = { position, current ->
                            val i = kotlin.math.floor((position.y - d.PanelPadding.toPx()) / d.ItemHeight.toPx()).toInt()
                            val hit = if (current < 0) i.coerceIn(0, items.size - 1) else i
                            if (currentItems.getOrNull(hit)?.enabled == true) hit else current
                        },
                        onDown = {
                            sweeping = true
                            scope.launch { highlight.snapTo(it.toFloat()) }
                            scope.launch { lit.animateTo(1f, GlassMotion.Tint.spec()) }
                        },
                        onEnter = {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            scope.launch { highlight.travelTo(it.toFloat(), d.LeadingSpec, d.TrailingSpec) }
                        },
                        onUp = { sweptTo ->
                            sweeping = false
                            scope.launch { lit.animateTo(0f, GlassMotion.Tint.spec()) }
                            currentItems.getOrNull(sweptTo)?.let(currentOnPick)
                        },
                    )
                },
            ),
        content = {
            Box(
                Modifier.drawBehind {
                    if (lit.value <= 0f) return@drawBehind
                    val pad = d.PanelPadding.toPx()
                    val row = d.ItemHeight.toPx()
                    val from = pad + highlight.start.value * row
                    val to = pad + (highlight.end.value + 1f) * row
                    drawRoundRect(
                        color = colors.highlightColor.fade(lit.value.coerceIn(0f, 1f)),
                        topLeft = Offset(pad, from),
                        size = Size((this.size.width - 2 * pad).coerceAtLeast(0f), (to - from).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(d.HighlightCorner.toPx()),
                    )
                },
            )
            items.forEachIndexed { i, item ->
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            // Nearest the button first.
                            val order = if (place.down) i else items.size - 1 - i
                            val from = (d.UnrollDelay + order * d.ItemStagger).coerceAtMost(0.8f)
                            val shown = GlassMotion.phase(out(), from, 1f)
                            alpha = shown
                            translationY = (if (place.down) -1f else 1f) * 12.dp.toPx() * (1f - shown)
                        }
                        .clickable(
                            interactionSource = null,
                            // The highlight is the indication.
                            indication = null,
                            enabled = expanded && item.enabled,
                            role = Role.Button,
                            onClick = { onPick(item) },
                        )
                        .padding(horizontal = d.PanelPadding + d.ItemPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(
                        LocalContentColor provides if (item.enabled) colors.itemContentColor else colors.disabledItemContentColor,
                    ) {
                        if (item.icon != null) {
                            Box(
                                Modifier.padding(end = d.ItemIconSpacing).size(d.ItemIconSize),
                                contentAlignment = Alignment.Center,
                            ) { item.icon.invoke() }
                        }
                        ProvideTextStyle(d.itemStyle) { Text(item.text, maxLines = 1) }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        // Asked for its own width (by intrinsics), or given what the panel is at right now.
        val own = !constraints.hasFixedWidth
        val rows = measurables.drop(1)
        val width = if (own) {
            rows.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        } else {
            place.panelWidth
        }
        val height = if (own) 0 else place.panelHeight
        if (own) return@Layout layout(width, height) {}
        val rowHeight = d.ItemHeight.roundToPx()
        val back = measurables.first().measure(Constraints.fixed(width, height))
        val placeables = rows.map { it.measure(Constraints.fixed(width, rowHeight)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Held to the corner nearest the button, where the panel starts.
            val x = if (place.toLeft) constraints.maxWidth - width else 0
            val y = if (place.down) 0 else constraints.maxHeight - height
            back.place(x, y)
            placeables.forEachIndexed { i, it -> it.place(x, y + d.PanelPadding.roundToPx() + i * rowHeight) }
        }
    }
}
