package dev.supergooey.materialglass.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import dev.supergooey.materialglass.motion.GlassMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Immutable
data class GlassStepperColors(
    val buttonColor: Color,
    val buttonContentColor: Color,
    val valueColor: Color,
    val valueContentColor: Color,
    val disabledContainerColor: Color,
    val disabledContentColor: Color,
)

object GlassStepperDefaults {
    val Height = 48.dp
    val ButtonWidth = 48.dp
    val ValueWidth = 64.dp

    /** The split button's seam: three pieces that read as one control. */
    val Gap = GlassSplitButtonDefaults.Gap

    /** The corners facing each other; the outer ones are round. */
    val InnerCorner = 8.dp

    val SymbolSize = 14.dp
    val SymbolWidth = 2.dp

    const val TintAlpha = 0.75f

    /** Holding a button repeats it, after this long... */
    const val RepeatDelayMillis = 450L

    /** ...this often... */
    const val RepeatIntervalMillis = 140L

    /** ...speeding up to this often. */
    const val FastestRepeatMillis = 45L

    val Appearance: GlassAppearance = GlassSplitButtonDefaults.Appearance.sizedFor(Height)

    /** The value giving way, and the far button after it: lags, and comes back past its size. */
    val ShoveSpec: AnimationSpec<Float> = GlassMotion.Shove.spec()

    val valueStyle: TextStyle
        @Composable get() = MaterialTheme.typography.titleMedium

    @Composable
    fun colors(
        buttonColor: Color = MaterialTheme.colorScheme.primary,
        buttonContentColor: Color = MaterialTheme.colorScheme.onPrimary,
        valueColor: Color = MaterialTheme.colorScheme.primaryContainer,
        valueContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        disabledContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContainerAlpha),
        disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = DisabledContentAlpha),
    ) = GlassStepperColors(
        buttonColor = buttonColor,
        buttonContentColor = buttonContentColor,
        valueColor = valueColor,
        valueContentColor = valueContentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )
}

/**
 * A whole number with a button to lower it and one to raise it: three pieces
 * of glass in a row that never gets wider. A pressed button takes room from
 * the value next to it, which gives way a moment later and springs back when
 * it's let go. The number rolls the way it changed.
 *
 * Hold a button to keep going, faster as it goes on, with a tick for each
 * step. A button that has nowhere left to go is disabled.
 *
 * Works in [dev.supergooey.materialglass.glass.InlineGlass].
 *
 * @param decreaseDescription what the minus button does, for accessibility
 * services; likewise [increaseDescription].
 * @param label how the value is written, e.g. with a unit.
 */
@Composable
fun GlassScope.GlassStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    decreaseDescription: String,
    increaseDescription: String,
    modifier: Modifier = Modifier,
    range: IntRange = 0..Int.MAX_VALUE,
    step: Int = 1,
    enabled: Boolean = true,
    colors: GlassStepperColors = GlassStepperDefaults.colors(),
    appearance: GlassAppearance = GlassStepperDefaults.Appearance,
    tintAlpha: Float = GlassStepperDefaults.TintAlpha,
    valueWidth: Dp = GlassStepperDefaults.ValueWidth,
    label: (Int) -> String = Int::toString,
) {
    require(step > 0) { "step has to be positive" }
    val d = GlassStepperDefaults
    val lower = remember { StepperPiece() }
    val raise = remember { StepperPiece() }
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val haptics = LocalHapticFeedback.current

    fun change(by: Int): Boolean {
        val next = stepped(currentValue, by, range)
        if (next == currentValue) return false
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        currentOnChange(next)
        return true
    }

    val round = d.Height / 2
    Layout(
        modifier = modifier.minimumInteractiveComponentSize(),
        content = {
            StepperButton(
                piece = lower,
                description = decreaseDescription,
                enabled = enabled && value > range.first,
                rest = GlassCorners(topStart = round, topEnd = d.InnerCorner, bottomEnd = d.InnerCorner, bottomStart = round),
                colors = colors,
                appearance = appearance,
                tintAlpha = tintAlpha,
                onStep = { change(-step) },
            ) { drawMinus(it, d.SymbolWidth, d.SymbolSize) }
            Box(
                modifier = Modifier
                    .semantics(mergeDescendants = true) {
                        stateDescription = label(value)
                        // The range is a hint for reading; a huge one would only confuse it.
                        if (range.last - range.first.toLong() < 10_000) {
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                value.toFloat(),
                                range.first.toFloat()..range.last.toFloat(),
                                ((range.last - range.first) / step - 1).coerceAtLeast(0),
                            )
                            setProgress { target -> enabled && change(target.roundToInt() - currentValue) }
                        }
                        if (!enabled) disabled()
                    }
                    .fillMaxSize()
                    .glass(appearance = appearance) {
                        corners = GlassCorners(d.InnerCorner)
                        tint = if (enabled) colors.valueColor.fade(tintAlpha) else colors.disabledContainerColor
                    }
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides if (enabled) colors.valueContentColor else colors.disabledContentColor,
                ) {
                    ProvideTextStyle(d.valueStyle) { RollingValue(value, label) }
                }
            }
            StepperButton(
                piece = raise,
                description = increaseDescription,
                enabled = enabled && value < range.last,
                rest = GlassCorners(topStart = d.InnerCorner, topEnd = round, bottomEnd = round, bottomStart = d.InnerCorner),
                colors = colors,
                appearance = appearance,
                tintAlpha = tintAlpha,
                onStep = { change(step) },
            ) { drawPlus(it, d.SymbolWidth, d.SymbolSize) }
        },
    ) { measurables, constraints ->
        val button = d.ButtonWidth.toPx()
        val gap = d.Gap.toPx()
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth - 2 * button - 2 * gap else Float.MAX_VALUE
        val middle = valueWidth.toPx().coerceAtMost(room).coerceAtLeast(0f)
        val total = 2 * button + 2 * gap + middle
        val height = d.Height.roundToPx()
        val growth = PressShape.growth(button)
        val trade = pressTrade(
            press = floatArrayOf(lower.press.value, 0f, raise.press.value),
            shove = floatArrayOf(lower.shove.value, 0f, raise.shove.value),
            growth = floatArrayOf(growth, 0f, growth),
        )
        // Edges are rounded, not widths, so the pieces that aren't moving don't shimmer.
        val edges = FloatArray(6)
        edges[1] = button + trade.sizes[0]
        edges[2] = edges[1] + gap + trade.gaps[0]
        edges[3] = edges[2] + middle + trade.sizes[1]
        edges[4] = edges[3] + gap + trade.gaps[1]
        edges[5] = total
        layout(total.roundToInt(), height) {
            measurables.forEachIndexed { i, measurable ->
                val left = edges[2 * i].roundToInt()
                val width = (edges[2 * i + 1].roundToInt() - left).coerceAtLeast(0)
                measurable.measure(Constraints.fixed(width, height)).placeRelative(left, 0)
            }
        }
    }
}

/** A button's two springs: how pressed it is, and how far its neighbor has given way. */
private class StepperPiece {
    val press = Animatable(0f)
    val shove = Animatable(0f)
}

@Composable
private fun GlassScope.StepperButton(
    piece: StepperPiece,
    description: String,
    enabled: Boolean,
    rest: GlassCorners,
    colors: GlassStepperColors,
    appearance: GlassAppearance,
    tintAlpha: Float,
    onStep: () -> Boolean,
    symbol: DrawScope.(Color) -> Unit,
) {
    val d = GlassStepperDefaults
    val interactionSource = remember { MutableInteractionSource() }
    PressSpring(interactionSource, piece.press, GlassMotion.pressSpec(), piece.shove, d.ShoveSpec)
    val pressed by interactionSource.collectIsPressedAsState()
    val squish = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = GlassMotion.squishSpec(),
        label = "squish",
    )
    // Set once a hold has repeated, so letting go isn't one more.
    var repeated by remember { mutableStateOf(false) }
    val currentOnStep by rememberUpdatedState(onStep)
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated = false
        delay(d.RepeatDelayMillis)
        var interval = d.RepeatIntervalMillis
        while (currentOnStep()) {
            repeated = true
            delay(interval)
            interval = (interval * 0.9f).toLong().coerceAtLeast(d.FastestRepeatMillis)
        }
    }
    val content = if (enabled) colors.buttonContentColor else colors.disabledContentColor
    Box(
        Modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { if (repeated) repeated = false else onStep() },
            )
            .semantics { contentDescription = description }
            .glass(appearance = appearance) {
                corners = rest.lerpTo(GlassCorners(PressShape.corner(d.Height)), squish.value)
                tint = if (enabled) colors.buttonColor.fade(tintAlpha) else colors.disabledContainerColor
            }
            .drawBehind { symbol(content) },
    )
}

/** The number, rolling up when it's raised and down when it's lowered. */
@Composable
private fun BoxScope.RollingValue(value: Int, label: (Int) -> String) {
    AnimatedContent(
        targetState = value,
        modifier = Modifier.align(Alignment.Center),
        transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            val slide = GlassMotion.CalmPress.copy(stiffness = 500f).specOf<IntOffset>()
            (slideInVertically(slide) { it * direction } + fadeIn(GlassMotion.Tint.spec()))
                .togetherWith(slideOutVertically(slide) { -it * direction } + fadeOut(GlassMotion.Tint.spec()))
                .using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "value",
    ) { Text(label(it), maxLines = 1, softWrap = false) }
}

private fun DrawScope.drawMinus(color: Color, width: Dp, side: Dp) {
    val half = side.toPx() / 2f
    drawLine(color, center - Offset(half, 0f), center + Offset(half, 0f), width.toPx(), StrokeCap.Round)
}

private fun DrawScope.drawPlus(color: Color, width: Dp, side: Dp) {
    drawMinus(color, width, side)
    val half = side.toPx() / 2f
    drawLine(color, center - Offset(0f, half), center + Offset(0f, half), width.toPx(), StrokeCap.Round)
}

/** [value] moved [by] some, kept in [range]; can't overflow. */
internal fun stepped(value: Int, by: Int, range: IntRange): Int =
    (value.toLong() + by).coerceIn(range.first.toLong(), range.last.toLong()).toInt()
