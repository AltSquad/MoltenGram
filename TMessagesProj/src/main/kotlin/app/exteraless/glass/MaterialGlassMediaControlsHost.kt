package app.exteraless.glass

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.components.GlassIconButton
import dev.supergooey.materialglass.components.GlassMediaControls
import dev.supergooey.materialglass.components.GlassMediaControlsDefaults
import dev.supergooey.materialglass.components.GlassSplitButtonDefaults
import dev.supergooey.materialglass.components.PressShape
import dev.supergooey.materialglass.components.PressSpring
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassGroup
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import dev.supergooey.materialglass.motion.GlassMotion
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import org.telegram.utils.glass.source.GlassSourceRenderNode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Immutable palette snapshot passed from Java player views (`PlayerSheet` / `PlayerMiniView`)
 * so MaterialGlass controls honor `playerColorStyle`, `playerPaletteStyle`, and the actual
 * backdrop darkness without hardcoding dark/white assumptions.
 */
@Immutable
data class PlayerGlassPalette(
    @JvmField val primary: Int,
    @JvmField val onPrimary: Int,
    @JvmField val primaryContainer: Int,
    @JvmField val onPrimaryContainer: Int,
    @JvmField val secondaryContainer: Int,
    @JvmField val surfaceContainerHigh: Int,
    @JvmField val onSurface: Int,
    @JvmField val isBackdropDark: Boolean,
)

/**
 * Live Compose `:materialglass` media controls built exclusively with real [GlassScope] +
 * offscreen cropped [GlassCapturedBackdrop] capture (zero flat fake glass drawables):
 * - [createTransportController] / [createSkipTransportController] host [GlassMediaControls]
 *   for `AudioPlayerAlert`.
 * - [createArtworkTransportController] hosts optical-glass [GlassMediaControls] plus optional
 *   shuffle/repeat [GlassIconButton]s over `PlayerSheet`'s unified `playerBackdropView`.
 * - [createIconButtonController] hosts top-bar `collapse`/`more` and `like` [GlassIconButton]s.
 * - [createActionGroupController] hosts the bottom action island / connected button group with
 *   full long-press support in both styles.
 * - [createMiniPillBackdrop] and [createMiniButtons] host `PlayerMiniView`'s full-card glass pill
 *   and compact controls honoring `PlayerStyle.mini*` without double refraction.
 */
object MaterialGlassMediaControlsHost {

    const val ICON_COLLAPSE = 0
    const val ICON_MORE = 1
    const val ICON_LIKE = 2

    private fun bumpTick(state: MutableIntState) {
        state.intValue = if (state.intValue == Int.MAX_VALUE) 0 else state.intValue + 1
    }

    private fun opaque(argb: Int): Color = Color(argb or 0xFF000000.toInt())

    private fun resolveAccent(
        accentArgb: Int,
        palette: PlayerGlassPalette?,
        schemePrimary: Color,
    ): Color = when {
        accentArgb != 0 -> opaque(accentArgb)
        palette != null -> opaque(palette.primary)
        else -> schemePrimary
    }

    /**
     * Single linear tint opacity curve derived from Glass clarity (0..100). Passed directly as
     * `tintAlpha` to glass components whose `withTint` multiplies `color.alpha * tintAlpha` once.
     */
    private fun currentPlayerTintAlpha(isBackdropDark: Boolean): Float {
        val t = LiquidGlassConfig.glassClarity.coerceIn(0, 100) / 100f
        return if (isBackdropDark) {
            (0.18f + t * 0.42f).coerceIn(0.16f, 0.60f)
        } else {
            (0.22f + t * 0.40f).coerceIn(0.20f, 0.62f)
        }
    }

    /**
     * Frosted MaterialGlass tint opacity for the mini-player pill and controls so artwork/list
     * content stays softly diffused behind the song title (matching Tabs / FilterChips).
     */
    private fun currentMiniGlassTintAlpha(): Float {
        val t = LiquidGlassConfig.glassClarity.coerceIn(0, 100) / 100f
        return (0.28f + t * 0.34f).coerceIn(0.24f, 0.62f)
    }

    /**
     * Dedicated frosted MaterialGlass appearance for the mini-player pill and buttons: bevel and
     * extrusion scale to [height] with soft blur, restrained refraction, minimal dispersion, and
     * a subtle rim instead of the high-contrast optical rim used by full-screen player controls.
     */
    private fun currentMiniGlassAppearance(height: Dp): GlassAppearance {
        val base = currentGlassAppearance(height)
        val rim = if (LiquidGlassConfig.materialGlassRim <= 0) 0f else base.rimStrength.coerceAtMost(0.55f)
        return base.copy(
            blurRadius = base.blurRadius.coerceIn(2.dp, 6.dp),
            strength = base.strength.coerceIn(18f, 44f),
            aberration = base.aberration.coerceAtMost(6f),
            rimStrength = rim,
            rimFloor = if (rim > 0.001f) base.rimFloor.coerceAtMost(0.08f) else 0f,
            shadeStrength = if (rim > 0.001f) base.shadeStrength.coerceAtMost(0.14f) else 0f,
        )
    }

    private fun currentOpticalGlassAppearance(height: Dp): GlassAppearance {
        val base = currentGlassAppearance(height)
        if (LiquidGlassConfig.materialGlassRim <= 0) {
            return base.copy(rimStrength = 0f, rimFloor = 0f, shadeStrength = 0f)
        }
        return base.copy(
            rimStrength = base.rimStrength.coerceIn(0.32f, 0.62f),
            rimFloor = base.rimFloor.coerceIn(0.04f, 0.10f),
            shadeStrength = base.shadeStrength.coerceIn(0.08f, 0.18f),
        )
    }

    private fun resolveContentOnGlass(
        container: Color,
        effectiveAlpha: Float,
        isBackdropDark: Boolean,
        preferredContent: Color? = null,
    ): Color {
        if (effectiveAlpha < 0.46f) {
            return if (isBackdropDark) Color.White else Color(0xFF14161A)
        }
        if (preferredContent != null) {
            val lumDiff = abs(container.luminance() - preferredContent.luminance())
            if (lumDiff > 0.35f) {
                return preferredContent
            }
        }
        return if (container.luminance() > 0.52f) Color(0xFF14161A) else Color.White
    }

    private class LongPressGlassGuardFrameLayout(
        context: Context,
        private val onLongClick: (() -> Unit)?,
    ) : GlassGuardFrameLayout(context) {
        private val handler = Handler(Looper.getMainLooper())
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var tracking = false
        private var longPressed = false
        private var leftEdge = false

        private val longPressRunnable = Runnable {
            if (!isAttachedToWindow || !tracking || leftEdge || onLongClick == null) return@Runnable
            longPressed = true
            tracking = false
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val cancel = MotionEvent.obtain(
                System.currentTimeMillis(),
                System.currentTimeMillis(),
                MotionEvent.ACTION_CANCEL,
                downX,
                downY,
                0,
            )
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            onLongClick.invoke()
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (onLongClick == null) {
                return super.dispatchTouchEvent(ev)
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    leftEdge = ev.rawX < AndroidUtilities.dp(40f)
                    longPressed = false
                    tracking = !leftEdge
                    handler.removeCallbacks(longPressRunnable)
                    if (tracking) {
                        handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (tracking && (abs(ev.rawX - downX) > touchSlop || abs(ev.rawY - downY) > touchSlop)) {
                        tracking = false
                        handler.removeCallbacks(longPressRunnable)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracking = false
                    handler.removeCallbacks(longPressRunnable)
                    if (longPressed) {
                        longPressed = false
                        return true
                    }
                }
            }
            return if (longPressed) true else super.dispatchTouchEvent(ev)
        }

        override fun onDetachedFromWindow() {
            tracking = false
            longPressed = false
            handler.removeCallbacks(longPressRunnable)
            super.onDetachedFromWindow()
        }
    }

    class TransportController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val playing: MutableState<Boolean>,
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
        private val scaleState: MutableFloatState,
        private val showModesState: MutableState<Boolean>,
        private val shuffleActiveState: MutableState<Boolean>,
        private val shuffleReversedState: MutableState<Boolean>,
        private val repeatModeState: MutableIntState,
        private val accentColorState: MutableIntState,
        private val paletteState: MutableState<PlayerGlassPalette?>,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            if (playing.value != isPlaying) {
                playing.value = isPlaying
            }
        }

        fun updateScale(scale: Float) {
            val clamped = scale.coerceIn(0.6f, 1.4f)
            if (scaleState.floatValue != clamped) {
                scaleState.floatValue = clamped
            }
        }

        fun updateModes(
            showModes: Boolean,
            shuffleActive: Boolean,
            shuffleReversed: Boolean,
            repeatMode: Int,
        ) {
            if (showModesState.value != showModes) showModesState.value = showModes
            if (shuffleActiveState.value != shuffleActive) shuffleActiveState.value = shuffleActive
            if (shuffleReversedState.value != shuffleReversed) shuffleReversedState.value = shuffleReversed
            if (repeatModeState.intValue != repeatMode) repeatModeState.intValue = repeatMode
        }

        fun updateAccentColor(accentArgb: Int) {
            if (accentColorState.intValue != accentArgb) accentColorState.intValue = accentArgb
        }

        fun updatePalette(palette: PlayerGlassPalette?) {
            if (paletteState.value != palette) {
                paletteState.value = palette
            }
        }

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    class IconButtonController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val activeState: MutableState<Boolean>,
        private val accentColorState: MutableIntState,
        private val paletteState: MutableState<PlayerGlassPalette?>,
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
    ) {
        fun setActive(active: Boolean) {
            if (activeState.value != active) {
                activeState.value = active
            }
        }

        fun setAccentColor(accentArgb: Int) {
            if (accentColorState.intValue != accentArgb) {
                accentColorState.intValue = accentArgb
            }
        }

        fun setPalette(palette: PlayerGlassPalette?) {
            if (paletteState.value != palette) {
                paletteState.value = palette
            }
        }

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    class ActionGroupController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val actionsState: MutableState<List<String>>,
        private val islandState: MutableState<Boolean>,
        private val speedActiveState: MutableState<Boolean>,
        private val lyricsActiveState: MutableState<Boolean>,
        private val sleepActiveState: MutableState<Boolean>,
        private val likeActiveState: MutableState<Boolean>,
        private val accentColorState: MutableIntState,
        private val paletteState: MutableState<PlayerGlassPalette?>,
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
    ) {
        fun updateActions(actions: List<String>, island: Boolean) {
            if (actionsState.value != actions) actionsState.value = actions
            if (islandState.value != island) islandState.value = island
        }

        fun updateStates(
            speedActive: Boolean,
            lyricsActive: Boolean,
            sleepActive: Boolean,
            likeActive: Boolean,
        ) {
            if (speedActiveState.value != speedActive) speedActiveState.value = speedActive
            if (lyricsActiveState.value != lyricsActive) lyricsActiveState.value = lyricsActive
            if (sleepActiveState.value != sleepActive) sleepActiveState.value = sleepActive
            if (likeActiveState.value != likeActive) likeActiveState.value = likeActive
        }

        fun setAccentColor(accentArgb: Int) {
            if (accentColorState.intValue != accentArgb) accentColorState.intValue = accentArgb
        }

        fun setPalette(palette: PlayerGlassPalette?) {
            if (paletteState.value != palette) {
                paletteState.value = palette
            }
        }

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    class MiniPillBackdropController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val backdropRootState: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
        private val glassSourceRootState: MutableState<View?>,
        private val backdropTick: MutableIntState,
        private val heightDpState: MutableIntState,
        private val alignEndState: MutableState<Boolean>,
        private val cornerRadiusDpState: MutableFloatState,
        private val morphProgressState: MutableFloatState,
        private val paletteState: MutableState<PlayerGlassPalette?>,
    ) {
        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                invalidateBackdrop()
            }
        }

        fun setGlassSourceRoot(root: View?) {
            if (glassSourceRootState.value !== root) {
                glassSourceRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setHeightDp(heightDp: Int) {
            val clamped = heightDp.coerceAtLeast(32)
            if (heightDpState.intValue != clamped) {
                heightDpState.intValue = clamped
                invalidateBackdrop()
            }
        }

        fun setAlignEnd(alignEnd: Boolean) {
            if (alignEndState.value != alignEnd) {
                alignEndState.value = alignEnd
                invalidateBackdrop()
            }
        }

        fun setCornerRadiusDp(radiusDp: Float) {
            val clamped = radiusDp.coerceAtLeast(0f)
            if (cornerRadiusDpState.floatValue != clamped) {
                cornerRadiusDpState.floatValue = clamped
            }
        }

        fun setMorphProgress(progress: Float) {
            val clamped = progress.coerceIn(0f, 1f)
            if (morphProgressState.floatValue != clamped) {
                morphProgressState.floatValue = clamped
            }
        }

        fun setPalette(palette: PlayerGlassPalette?) {
            if (paletteState.value != palette) {
                paletteState.value = palette
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    class MiniButtonsController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val playing: MutableState<Boolean>,
        private val progressState: MutableFloatState,
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
        private val glassSourceRootState: MutableState<View?>,
        private val showPrevState: MutableState<Boolean>,
        private val showNextState: MutableState<Boolean>,
        private val showCloseState: MutableState<Boolean>,
        private val showRingState: MutableState<Boolean>,
        private val wavyState: MutableState<Boolean>,
        private val compactState: MutableState<Boolean>,
        private val accentColorState: MutableIntState,
        private val paletteState: MutableState<PlayerGlassPalette?>,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            if (playing.value != isPlaying) {
                playing.value = isPlaying
            }
        }

        fun updateProgress(progress: Float) {
            val clamped = progress.coerceIn(0f, 1f)
            if (progressState.floatValue != clamped) {
                progressState.floatValue = clamped
            }
        }

        fun updateConfig(
            showPrev: Boolean,
            showNext: Boolean,
            showClose: Boolean,
            showRing: Boolean,
            wavy: Boolean,
            compact: Boolean,
            accentArgb: Int,
        ) {
            if (showPrevState.value != showPrev) showPrevState.value = showPrev
            if (showNextState.value != showNext) showNextState.value = showNext
            if (showCloseState.value != showClose) showCloseState.value = showClose
            if (showRingState.value != showRing) showRingState.value = showRing
            if (wavyState.value != wavy) wavyState.value = wavy
            if (compactState.value != compact) compactState.value = compact
            if (accentColorState.intValue != accentArgb) accentColorState.intValue = accentArgb
        }

        fun setPalette(palette: PlayerGlassPalette?) {
            if (paletteState.value != palette) {
                paletteState.value = palette
            }
        }

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                invalidateBackdrop()
            }
        }

        fun setGlassSourceRoot(root: View?) {
            if (glassSourceRootState.value !== root) {
                glassSourceRootState.value = root
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    fun interface TransportAction {
        fun run()
    }

    fun interface PlayingToggle {
        fun onToggle(play: Boolean)
    }

    fun interface ActionCallback {
        fun onAction(actionId: String)
    }

    private fun GlassCorners.lerpCornersTo(target: GlassCorners, fraction: Float): GlassCorners = GlassCorners(
        topStart = lerp(topStart, target.topStart, fraction),
        topEnd = lerp(topEnd, target.topEnd, fraction),
        bottomEnd = lerp(bottomEnd, target.bottomEnd, fraction),
        bottomStart = lerp(bottomStart, target.bottomStart, fraction),
    )

    @JvmStatic
    fun createTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayingChange: PlayingToggle,
        onReplay: TransportAction,
        onForward: TransportAction,
    ): TransportController? = buildTransportController(
        parent = parent,
        backdropRoot = backdropRoot,
        useSkipIcons = false,
        alwaysShowSides = false,
        onPlayingChange = onPlayingChange,
        onReplay = onReplay,
        onForward = onForward,
        onShuffleToggle = null,
        onRepeatToggle = null,
        initialPalette = null,
    )

    @JvmStatic
    fun createSkipTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayingChange: PlayingToggle,
        onPrevious: TransportAction,
        onNext: TransportAction,
    ): TransportController? = buildTransportController(
        parent = parent,
        backdropRoot = backdropRoot,
        useSkipIcons = true,
        alwaysShowSides = true,
        onPlayingChange = onPlayingChange,
        onReplay = onPrevious,
        onForward = onNext,
        onShuffleToggle = null,
        onRepeatToggle = null,
        initialPalette = null,
    )

    @JvmStatic
    @JvmOverloads
    fun createArtworkTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayingChange: PlayingToggle,
        onPrevious: TransportAction,
        onNext: TransportAction,
        onShuffleToggle: TransportAction? = null,
        onRepeatToggle: TransportAction? = null,
        initialPalette: PlayerGlassPalette? = null,
    ): TransportController? = buildTransportController(
        parent = parent,
        backdropRoot = backdropRoot,
        useSkipIcons = true,
        alwaysShowSides = true,
        onPlayingChange = onPlayingChange,
        onReplay = onPrevious,
        onForward = onNext,
        onShuffleToggle = onShuffleToggle,
        onRepeatToggle = onRepeatToggle,
        initialPalette = initialPalette,
    )

    private fun buildTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        useSkipIcons: Boolean,
        alwaysShowSides: Boolean,
        onPlayingChange: PlayingToggle,
        onReplay: TransportAction,
        onForward: TransportAction,
        onShuffleToggle: TransportAction?,
        onRepeatToggle: TransportAction?,
        initialPalette: PlayerGlassPalette?,
    ): TransportController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)
        val scaleState = mutableFloatStateOf(1f)
        val showModesState = mutableStateOf(onShuffleToggle != null && onRepeatToggle != null)
        val shuffleActiveState = mutableStateOf(false)
        val shuffleReversedState = mutableStateOf(false)
        val repeatModeState = mutableIntStateOf(0)
        val accentColorState = mutableIntStateOf(0)
        val paletteState = mutableStateOf(initialPalette)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val palette = paletteState.value
                    val isDark = palette?.isBackdropDark ?: Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val safeScale = scaleState.floatValue.coerceIn(0.6f, 1.4f)
                    val appearance = remember(version, safeScale) {
                        val targetH = GlassMediaControlsDefaults.Height * safeScale
                        currentOpticalGlassAppearance(targetH)
                    }
                    val modeAppearance = remember(version) {
                        currentOpticalGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val tintAlpha = remember(version, isDark) {
                        currentPlayerTintAlpha(isDark)
                    }
                    val accent = resolveAccent(accentColorState.intValue, palette, scheme.primary)
                    val onAccentPref = palette?.let { opaque(it.onPrimary) } ?: scheme.onPrimary
                    val playingContainer = accent
                    val onAccent = resolveContentOnGlass(
                        container = playingContainer,
                        effectiveAlpha = tintAlpha,
                        isBackdropDark = isDark,
                        preferredContent = onAccentPref,
                    )
                    val sideContainer = palette?.let { opaque(it.primaryContainer) }
                        ?: currentGlassNeutralSurfaceTint(isDark, scheme)
                    val sideContentPref = palette?.let { opaque(it.onPrimaryContainer) }
                        ?: currentGlassNeutralContentColor(isDark, scheme, sideContainer)
                    val sideContent = resolveContentOnGlass(
                        container = sideContainer,
                        effectiveAlpha = tintAlpha,
                        isBackdropDark = isDark,
                        preferredContent = sideContentPref,
                    )
                    val pausedContainer = palette?.let { opaque(it.primaryContainer) } ?: sideContainer
                    val pausedContent = resolveContentOnGlass(
                        container = pausedContainer,
                        effectiveAlpha = tintAlpha,
                        isBackdropDark = isDark,
                        preferredContent = sideContentPref,
                    )
                    val colors = GlassMediaControlsDefaults.colors(
                        sideContainerColor = sideContainer,
                        sideContentColor = sideContent,
                        pausedContainerColor = pausedContainer,
                        pausedContentColor = pausedContent,
                        playingContainerColor = playingContainer,
                        playingContentColor = onAccent,
                    )
                    val replayVec = if (useSkipIcons) MaterialGlassIcons.SkipPrevious else MaterialGlassIcons.Replay10
                    val forwardVec = if (useSkipIcons) MaterialGlassIcons.SkipNext else MaterialGlassIcons.Forward10
                    val replayDesc = if (useSkipIcons) "Previous" else "Replay 10 seconds"
                    val forwardDesc = if (useSkipIcons) "Next" else "Forward 10 seconds"
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember(palette, isDark) {
                        {
                            palette?.surfaceContainerHigh ?: Theme.getColor(Theme.key_player_background)
                        }
                    }

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColorProvider = backdropFallback,
                            glassSource = glassSourceState.value,
                        )
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            if (showModesState.value && onShuffleToggle != null && onRepeatToggle != null) {
                                val shuffleOn = shuffleActiveState.value || shuffleReversedState.value
                                val repeatMode = repeatModeState.intValue
                                val repeatOn = repeatMode in 1..3
                                val modeNeutral = palette?.let { opaque(it.surfaceContainerHigh) }
                                    ?: currentGlassNeutralSurfaceTint(isDark, scheme)
                                val modeNeutralContent = resolveContentOnGlass(
                                    container = modeNeutral,
                                    effectiveAlpha = tintAlpha,
                                    isBackdropDark = isDark,
                                    preferredContent = palette?.let { opaque(it.onSurface) } ?: scheme.onSurface,
                                )
                                val activeContainer = palette?.let { opaque(it.secondaryContainer) } ?: accent
                                val activeContent = resolveContentOnGlass(
                                    container = activeContainer,
                                    effectiveAlpha = tintAlpha,
                                    isBackdropDark = isDark,
                                    preferredContent = palette?.let { opaque(it.onPrimaryContainer) } ?: onAccentPref,
                                )
                                val badgeBg = accent
                                val badgeFg = resolveContentOnGlass(
                                    container = badgeBg,
                                    effectiveAlpha = 1f,
                                    isBackdropDark = isDark,
                                    preferredContent = onAccentPref,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    GlassIconButton(
                                        onClick = { onShuffleToggle.run() },
                                        size = GlassButtonSize.Small,
                                        containerColor = if (shuffleOn) activeContainer else modeNeutral,
                                        contentColor = if (shuffleOn) activeContent else modeNeutralContent,
                                        tintAlpha = tintAlpha,
                                        appearance = modeAppearance,
                                    ) {
                                        Icon(
                                            imageVector = if (shuffleReversedState.value) MaterialGlassIcons.SwapHoriz else MaterialGlassIcons.Shuffle,
                                            contentDescription = "Shuffle",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Box(contentAlignment = Alignment.Center) {
                                        GlassIconButton(
                                            onClick = { onRepeatToggle.run() },
                                            size = GlassButtonSize.Small,
                                            containerColor = if (repeatOn) activeContainer else modeNeutral,
                                            contentColor = if (repeatOn) activeContent else modeNeutralContent,
                                            tintAlpha = tintAlpha,
                                            appearance = modeAppearance,
                                        ) {
                                            Icon(
                                                imageVector = if (repeatMode == 2) MaterialGlassIcons.RepeatOne else MaterialGlassIcons.Repeat,
                                                contentDescription = "Repeat",
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        if (repeatMode == 2 || repeatMode == 3) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 2.dp, y = (-2).dp)
                                                    .size(if (repeatMode == 2) 14.dp else 10.dp)
                                                    .background(badgeBg, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (repeatMode == 2) {
                                                    Text(
                                                        text = "1",
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = badgeFg,
                                                        lineHeight = 9.sp,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            GlassMediaControls(
                                playing = playingState.value,
                                onPlayingChange = { next ->
                                    playingState.value = next
                                    onPlayingChange.onToggle(next)
                                },
                                onReplay = { onReplay.run() },
                                onForward = { onForward.run() },
                                colors = colors,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                                replayIcon = replayVec,
                                forwardIcon = forwardVec,
                                replayContentDescription = replayDesc,
                                forwardContentDescription = forwardDesc,
                                alwaysShowSides = alwaysShowSides,
                                scale = safeScale,
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return TransportController(
            view = wrapper,
            composeView = composeView,
            playing = playingState,
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
            glassSourceState = glassSourceState,
            scaleState = scaleState,
            showModesState = showModesState,
            shuffleActiveState = shuffleActiveState,
            shuffleReversedState = shuffleReversedState,
            repeatModeState = repeatModeState,
            accentColorState = accentColorState,
            paletteState = paletteState,
        )
    }

    @JvmStatic
    @JvmOverloads
    fun createIconButtonController(
        parent: ViewGroup,
        backdropRoot: View?,
        iconType: Int,
        onClick: TransportAction,
        onLongClick: TransportAction? = null,
        initialPalette: PlayerGlassPalette? = null,
    ): IconButtonController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val activeState = mutableStateOf(false)
        val accentColorState = mutableIntStateOf(0)
        val paletteState = mutableStateOf(initialPalette)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)

        val wrapper = LongPressGlassGuardFrameLayout(
            context = parent.context,
            onLongClick = onLongClick?.let { { it.run() } },
        ).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val palette = paletteState.value
                    val isDark = palette?.isBackdropDark ?: Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentOpticalGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val tintAlpha = remember(version, isDark) {
                        currentPlayerTintAlpha(isDark)
                    }
                    val active = activeState.value
                    val accent = resolveAccent(accentColorState.intValue, palette, scheme.primary)
                    val containerColor = if (active && iconType == ICON_LIKE) {
                        accent
                    } else {
                        palette?.let { opaque(it.surfaceContainerHigh) }
                            ?: currentGlassNeutralSurfaceTint(isDark, scheme)
                    }
                    val preferredContent = if (active && iconType == ICON_LIKE) {
                        palette?.let { opaque(it.onPrimary) } ?: scheme.onPrimary
                    } else {
                        palette?.let { opaque(it.onSurface) } ?: scheme.onSurface
                    }
                    val contentColor = resolveContentOnGlass(
                        container = containerColor,
                        effectiveAlpha = tintAlpha,
                        isBackdropDark = isDark,
                        preferredContent = preferredContent,
                    )
                    val icon = when (iconType) {
                        ICON_COLLAPSE -> Icons.Filled.KeyboardArrowDown
                        ICON_MORE -> Icons.Filled.MoreVert
                        else -> if (active) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
                    }
                    val desc = when (iconType) {
                        ICON_COLLAPSE -> "Collapse"
                        ICON_MORE -> "More"
                        else -> if (active) "Remove from profile" else "Save to profile"
                    }
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember(palette) {
                        {
                            palette?.surfaceContainerHigh ?: Theme.getColor(Theme.key_player_background)
                        }
                    }

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColorProvider = backdropFallback,
                            glassSource = glassSourceState.value,
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassIconButton(
                                onClick = { onClick.run() },
                                size = GlassButtonSize.Small,
                                containerColor = containerColor,
                                contentColor = contentColor,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = desc,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return IconButtonController(
            view = wrapper,
            composeView = composeView,
            activeState = activeState,
            accentColorState = accentColorState,
            paletteState = paletteState,
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
            glassSourceState = glassSourceState,
        )
    }

    @JvmStatic
    @JvmOverloads
    fun createActionGroupController(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionCallback,
        onActionLongClick: ActionCallback? = null,
        initialPalette: PlayerGlassPalette? = null,
    ): ActionGroupController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val actionsState = mutableStateOf(listOf("speed", "lyrics", "playlist", "sleep", "queue"))
        val islandState = mutableStateOf(false)
        val speedActiveState = mutableStateOf(false)
        val lyricsActiveState = mutableStateOf(false)
        val sleepActiveState = mutableStateOf(false)
        val likeActiveState = mutableStateOf(false)
        val accentColorState = mutableIntStateOf(0)
        val paletteState = mutableStateOf(initialPalette)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val palette = paletteState.value
                    val isDark = palette?.isBackdropDark ?: Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val actions = actionsState.value
                    val island = islandState.value
                    val targetHeight = if (island) 52.dp else GlassButtonSize.Medium.height
                    val appearance = remember(version, targetHeight) {
                        currentOpticalGlassAppearance(targetHeight)
                    }
                    val tintAlpha = remember(version, isDark) {
                        currentPlayerTintAlpha(isDark)
                    }
                    val accent = resolveAccent(accentColorState.intValue, palette, scheme.primary)
                    val onAccentPref = palette?.let { opaque(it.onPrimary) } ?: scheme.onPrimary
                    val checkedList = actions.map { id ->
                        when (id) {
                            "speed" -> speedActiveState.value
                            "lyrics" -> lyricsActiveState.value
                            "sleep" -> sleepActiveState.value
                            "like" -> likeActiveState.value
                            else -> false
                        }
                    }
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember(palette) {
                        {
                            palette?.surfaceContainerHigh ?: Theme.getColor(Theme.key_player_background)
                        }
                    }

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColorProvider = backdropFallback,
                            glassSource = glassSourceState.value,
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (actions.isNotEmpty()) {
                                val neutralContainer = palette?.let { opaque(it.surfaceContainerHigh) }
                                    ?: currentGlassNeutralSurfaceTint(isDark, scheme)
                                val neutralContent = resolveContentOnGlass(
                                    container = neutralContainer,
                                    effectiveAlpha = tintAlpha,
                                    isBackdropDark = isDark,
                                    preferredContent = palette?.let { opaque(it.onSurface) } ?: scheme.onSurface,
                                )
                                val checkedContainer = accent
                                val checkedContent = resolveContentOnGlass(
                                    container = checkedContainer,
                                    effectiveAlpha = tintAlpha,
                                    isBackdropDark = isDark,
                                    preferredContent = onAccentPref,
                                )
                                if (island) {
                                    ActionIslandRow(
                                        actions = actions,
                                        checkedList = checkedList,
                                        activeContainer = checkedContainer,
                                        activeContent = checkedContent,
                                        containerColor = neutralContainer,
                                        contentColor = neutralContent,
                                        tintAlpha = tintAlpha,
                                        appearance = appearance,
                                        onAction = onAction,
                                        onActionLongClick = onActionLongClick,
                                    )
                                } else {
                                    ActionButtonsGroupRow(
                                        actions = actions,
                                        checkedList = checkedList,
                                        containerColor = neutralContainer,
                                        contentColor = neutralContent,
                                        checkedContainerColor = checkedContainer,
                                        checkedContentColor = checkedContent,
                                        tintAlpha = tintAlpha,
                                        appearance = appearance,
                                        onAction = onAction,
                                        onActionLongClick = onActionLongClick,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return ActionGroupController(
            view = wrapper,
            composeView = composeView,
            actionsState = actionsState,
            islandState = islandState,
            speedActiveState = speedActiveState,
            lyricsActiveState = lyricsActiveState,
            sleepActiveState = sleepActiveState,
            likeActiveState = likeActiveState,
            accentColorState = accentColorState,
            paletteState = paletteState,
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
            glassSourceState = glassSourceState,
        )
    }

    /**
     * Connected M3 Expressive glass button group with full [combinedClickable] long-press
     * support (e.g. Playlist -> open playlists, Like -> save to Saved Messages), matching
     * [dev.supergooey.materialglass.components.GlassButtonGroup] geometry and press squish.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun GlassScope.ActionButtonsGroupRow(
        actions: List<String>,
        checkedList: List<Boolean>,
        containerColor: Color,
        contentColor: Color,
        checkedContainerColor: Color,
        checkedContentColor: Color,
        tintAlpha: Float,
        appearance: GlassAppearance,
        onAction: ActionCallback,
        onActionLongClick: ActionCallback?,
    ) {
        val count = actions.size
        val size = GlassButtonSize.Medium
        val gap = 4.dp
        val spatialSpec = GlassMotion.pressSpec<Float>()
        val group = remember { GlassGroup(mergeRadius = 0.dp) }
        val presses = remember(count) { List(count) { Animatable(0f) } }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                for (index in 0 until count) {
                    val id = actions[index]
                    val checked = checkedList[index]
                    val interactionSource = remember(id) { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    PressSpring(interactionSource, presses[index], spatialSpec)
                    val squish by animateFloatAsState(
                        targetValue = if (pressed) 1f else 0f,
                        animationSpec = GlassMotion.squishSpec(),
                        label = "actionBtnSquish",
                    )
                    val checkedProgress = remember(id) { Animatable(if (checked) 1f else 0f) }
                    LaunchedEffect(checked) {
                        checkedProgress.animateTo(
                            if (checked) 1f else 0f,
                            GlassSplitButtonDefaults.checkedSpec(Spring.StiffnessMediumLow),
                        )
                    }
                    val c = checkedProgress.value
                    val cc = c.coerceIn(0f, 1f)
                    val full = size.height / 2
                    val inner = lerp(size.innerCorner, full, c)
                    val leading = index == 0
                    val trailing = index == count - 1
                    val restCorners = GlassCorners(
                        topStart = if (leading) full else inner,
                        topEnd = if (trailing) full else inner,
                        bottomEnd = if (trailing) full else inner,
                        bottomStart = if (leading) full else inner,
                    )
                    val corners = restCorners.lerpCornersTo(GlassCorners(PressShape.corner(size.height)), squish)
                    val baseTint = lerp(containerColor, checkedContainerColor, cc)
                    val tint = baseTint.copy(alpha = baseTint.alpha * tintAlpha)
                    val itemContent = lerp(contentColor, checkedContentColor, cc)

                    Box(
                        modifier = Modifier
                            .glass(
                                corners = corners,
                                tint = tint,
                                group = group,
                                appearance = appearance,
                            )
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Button,
                                onClick = { onAction.onAction(id) },
                                onLongClick = onActionLongClick?.let { cb ->
                                    { cb.onAction(id) }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides itemContent) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = actionIcon(id, checked),
                                    contentDescription = id,
                                    modifier = Modifier.size(22.dp),
                                )
                                if (id == "sleep" && checked) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-3).dp)
                                            .size(6.dp)
                                            .background(itemContent, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val spacingPx = gap.roundToPx()
            val totalSpacing = spacingPx * (count - 1).coerceAtLeast(0)
            val height = size.height.roundToPx()
            val intrinsic = IntArray(count) { measurables[it].maxIntrinsicWidth(height) }
            val fillWidth = constraints.minWidth - totalSpacing
            val base = if (count > 0 && fillWidth > intrinsic.sum()) {
                IntArray(count) { maxOf(fillWidth / count, intrinsic[it]) }
            } else {
                intrinsic
            }
            val widths = base.copyOf()
            if (count > 1) {
                for (i in 0 until count) {
                    val t = presses[i].value.coerceAtLeast(0f)
                    if (t == 0f) continue
                    when (i) {
                        0, count - 1 -> {
                            val neighbor = if (i == 0) i + 1 else i - 1
                            val growth = (t * PressShape.growth(base[i].toFloat())).roundToInt()
                            widths[neighbor] -= growth
                            widths[i] += growth
                        }
                        else -> {
                            val growth = (t * PressShape.growth(base[i].toFloat()) / 2f).roundToInt()
                            widths[i - 1] -= growth
                            widths[i + 1] -= growth
                            widths[i] += growth * 2
                        }
                    }
                }
            }
            val tops = IntArray(count)
            val placeables = measurables.mapIndexed { i, measurable ->
                val w = widths[i].coerceAtLeast(0)
                val h = height * PressShape.scale(presses[i].value)
                tops[i] = ((height - h) / 2f).roundToInt()
                val bottom = ((height + h) / 2f).roundToInt()
                measurable.measure(Constraints.fixed(w, bottom - tops[i]))
            }
            val width = (placeables.sumOf { it.width } + totalSpacing)
                .coerceIn(constraints.minWidth, constraints.maxWidth)
            layout(width, height) {
                var x = 0
                placeables.forEachIndexed { i, placeable ->
                    placeable.placeRelative(x, tops[i])
                    x += placeable.width + spacingPx
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun GlassScope.ActionIslandRow(
        actions: List<String>,
        checkedList: List<Boolean>,
        activeContainer: Color,
        activeContent: Color,
        containerColor: Color,
        contentColor: Color,
        tintAlpha: Float,
        appearance: GlassAppearance,
        onAction: ActionCallback,
        onActionLongClick: ActionCallback?,
    ) {
        val itemSize = if (actions.size > 5) 38.dp else 44.dp
        val gap = if (actions.size > 5) 2.dp else 4.dp
        val activeChipBg = activeContainer.copy(alpha = (0.36f + tintAlpha * 0.54f).coerceIn(0.36f, 0.90f))

        Row(
            modifier = Modifier
                .wrapContentWidth()
                .height(52.dp)
                .glass(
                    corners = GlassCorners(26.dp),
                    tint = containerColor.copy(alpha = containerColor.alpha * tintAlpha),
                    appearance = appearance,
                )
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEachIndexed { idx, id ->
                val active = checkedList[idx]
                val interactionSource = remember(id) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .clip(CircleShape)
                        .then(
                            if (active) Modifier.background(activeChipBg, CircleShape) else Modifier
                        )
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = { onAction.onAction(id) },
                            onLongClick = onActionLongClick?.let { cb ->
                                { cb.onAction(id) }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = actionIcon(id, active),
                        contentDescription = id,
                        modifier = Modifier.size(21.dp),
                        tint = if (active) activeContent else contentColor,
                    )
                    if (id == "sleep" && active) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-8).dp, y = 8.dp)
                                .size(6.dp)
                                .background(activeContent, CircleShape),
                        )
                    }
                }
            }
        }
    }

    private fun actionIcon(actionId: String, active: Boolean): ImageVector = when (actionId) {
        "speed" -> MaterialGlassIcons.Speed
        "lyrics" -> MaterialGlassIcons.Lyrics
        "playlist" -> MaterialGlassIcons.PlaylistAdd
        "sleep" -> MaterialGlassIcons.Bedtime
        "queue" -> MaterialGlassIcons.QueueMusic
        "share" -> Icons.Filled.Share
        "like" -> if (active) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
        else -> MaterialGlassIcons.QueueMusic
    }

    @JvmStatic
    @JvmOverloads
    fun createMiniPillBackdrop(
        parent: ViewGroup,
        backdropRoot: View?,
        initialPalette: PlayerGlassPalette? = null,
        heightDp: Int = 58,
        alignEnd: Boolean = false,
    ): MiniPillBackdropController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)
        val glassSourceRootState = mutableStateOf<View?>(null)
        val backdropTick = mutableIntStateOf(0)
        val initialHeightDp = heightDp.coerceAtLeast(32)
        val heightDpState = mutableIntStateOf(initialHeightDp)
        val alignEndState = mutableStateOf(alignEnd)
        val cornerRadiusDpState = mutableFloatStateOf(initialHeightDp / 2f)
        val morphProgressState = mutableFloatStateOf(0f)
        val paletteState = mutableStateOf(initialPalette)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val palette = paletteState.value
                    val dark = palette?.isBackdropDark ?: Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val effectiveHeightDp = heightDpState.intValue.coerceAtLeast(32)
                    val isAlignEnd = alignEndState.value
                    val appearance = remember(version, effectiveHeightDp) {
                        currentMiniGlassAppearance(effectiveHeightDp.dp)
                    }
                    val tintAlpha = remember(version) {
                        currentMiniGlassTintAlpha()
                    }
                    val baseTint = remember(version, dark, scheme, palette) {
                        if (palette != null) {
                            applyGlassTint(opaque(palette.primaryContainer))
                        } else {
                            currentGlassSurfaceTint(dark, scheme)
                        }
                    }
                    val morph = morphProgressState.floatValue.coerceIn(0f, 1f)
                    val baseCornerDp = cornerRadiusDpState.floatValue.coerceAtLeast(0f)
                    val morphCornerTargetDp = effectiveHeightDp / 2f
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember(palette) {
                        { palette?.primaryContainer ?: Theme.getColor(Theme.key_windowBackgroundWhite) }
                    }

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColorProvider = backdropFallback,
                            glassSource = glassSourceState.value,
                            glassSourceRoot = glassSourceRootState.value,
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = if (isAlignEnd) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            Box(
                                modifier = Modifier
                                    .layout { measurable, constraints ->
                                        val maxW = constraints.maxWidth
                                        val h = constraints.maxHeight
                                        val targetW = if (morph > 0.001f && maxW > h) {
                                            (maxW - (maxW - h) * morph).roundToInt().coerceAtLeast(h)
                                        } else {
                                            maxW
                                        }
                                        val placeable = measurable.measure(
                                            constraints.copy(
                                                minWidth = targetW,
                                                maxWidth = targetW,
                                                minHeight = h,
                                                maxHeight = h,
                                            ),
                                        )
                                        layout(maxW, h) {
                                            val x = if (isAlignEnd) maxW - targetW else 0
                                            placeable.place(x, 0)
                                        }
                                    }
                                    .fillMaxHeight()
                                    .glass(
                                        corners = GlassCorners(
                                            (baseCornerDp + (morphCornerTargetDp - baseCornerDp) * morph).dp
                                        ),
                                        tint = baseTint.copy(alpha = tintAlpha),
                                        appearance = appearance,
                                    ),
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return MiniPillBackdropController(
            view = wrapper,
            composeView = composeView,
            backdropRootState = backdropRootState,
            glassSourceState = glassSourceState,
            glassSourceRootState = glassSourceRootState,
            backdropTick = backdropTick,
            heightDpState = heightDpState,
            alignEndState = alignEndState,
            cornerRadiusDpState = cornerRadiusDpState,
            morphProgressState = morphProgressState,
            paletteState = paletteState,
        )
    }

    @JvmStatic
    @JvmOverloads
    fun createMiniButtons(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayToggle: TransportAction,
        onNext: TransportAction,
        onClose: TransportAction,
        onPrev: TransportAction? = null,
        initialPalette: PlayerGlassPalette? = null,
    ): MiniButtonsController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val progressState = mutableFloatStateOf(0f)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)
        val glassSourceRootState = mutableStateOf<View?>(null)
        val showPrevState = mutableStateOf(false)
        val showNextState = mutableStateOf(true)
        val showCloseState = mutableStateOf(true)
        val showRingState = mutableStateOf(true)
        val wavyState = mutableStateOf(true)
        val compactState = mutableStateOf(false)
        val accentColorState = mutableIntStateOf(0)
        val paletteState = mutableStateOf(initialPalette)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            outlineProvider = null
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val palette = paletteState.value
                    val dark = palette?.isBackdropDark ?: Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val btnSize = if (compactState.value) GlassButtonSize.ExtraSmall else GlassButtonSize.Small
                    val appearance = remember(version, btnSize) {
                        currentMiniGlassAppearance(btnSize.height)
                    }
                    val secondaryAppearance = remember(appearance) {
                        appearance.copy(
                            rimStrength = appearance.rimStrength * 0.35f,
                            rimFloor = 0f,
                            shadeStrength = 0f,
                        )
                    }
                    val tintAlpha = remember(version) {
                        currentMiniGlassTintAlpha()
                    }
                    val secondaryTintAlpha = remember(tintAlpha) {
                        (tintAlpha * 0.25f).coerceIn(0.08f, 0.18f)
                    }
                    val pillSurface = remember(version, dark, scheme, palette) {
                        if (palette != null) {
                            applyGlassTint(opaque(palette.primaryContainer))
                        } else {
                            currentGlassSurfaceTint(dark, scheme)
                        }
                    }
                    val pillContent = remember(version, dark, scheme, palette, pillSurface, tintAlpha) {
                        if (palette != null) {
                            resolveContentOnGlass(
                                container = pillSurface,
                                effectiveAlpha = tintAlpha,
                                isBackdropDark = dark,
                                preferredContent = opaque(palette.onPrimaryContainer),
                            )
                        } else {
                            currentGlassSurfaceContentColor(scheme, pillSurface)
                        }
                    }
                    val playTint = if (accentColorState.intValue != 0 || palette != null) {
                        resolveAccent(accentColorState.intValue, palette, scheme.primary)
                    } else {
                        applyGlassTint(scheme.primary, 0.85f)
                    }
                    val playContent = resolveContentOnGlass(
                        container = playTint,
                        effectiveAlpha = tintAlpha,
                        isBackdropDark = dark,
                        preferredContent = palette?.let { opaque(it.onPrimary) } ?: scheme.onPrimary,
                    )
                    val secondaryContainer = remember(pillSurface, pillContent, dark) {
                        lerp(pillSurface, if (dark) Color.White else pillContent, if (dark) 0.10f else 0.06f)
                    }
                    val secondaryContent = pillContent
                    val ringColor = if (accentColorState.intValue != 0 || palette != null) playTint else scheme.primary
                    val count = 1 +
                        (if (showPrevState.value && onPrev != null) 1 else 0) +
                        (if (showNextState.value) 1 else 0) +
                        (if (showCloseState.value) 1 else 0)
                    val slotDp = if (compactState.value) 40.dp else 46.dp
                    val gapDp = 4.dp
                    val rowWidth = slotDp * count + gapDp * (count - 1) + 14.dp
                    val rowHeight = if (compactState.value) 50.dp else 56.dp
                    val boxModifier = Modifier
                        .width(rowWidth)
                        .height(rowHeight)

                    // Render mini-player buttons with InlineGlass to eliminate double refraction
                    // over the parent glass pill's own GlassCapturedBackdrop.
                    InlineGlass {
                        MiniButtonsRow(
                            modifier = boxModifier,
                            btnSize = btnSize,
                            showPrev = showPrevState.value && onPrev != null,
                            showNext = showNextState.value,
                            showClose = showCloseState.value,
                            showRing = showRingState.value,
                            wavy = wavyState.value,
                            isPlaying = playingState.value,
                            progressState = progressState,
                            primaryContainer = playTint,
                            primaryContent = playContent,
                            ringColor = ringColor,
                            secondaryContainer = secondaryContainer,
                            secondaryContent = secondaryContent,
                            tintAlpha = tintAlpha,
                            secondaryTintAlpha = secondaryTintAlpha,
                            appearance = appearance,
                            secondaryAppearance = secondaryAppearance,
                            onPrev = onPrev,
                            onPlayToggle = onPlayToggle,
                            onNext = onNext,
                            onClose = onClose,
                        )
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        return MiniButtonsController(
            view = wrapper,
            composeView = composeView,
            playing = playingState,
            progressState = progressState,
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
            glassSourceState = glassSourceState,
            glassSourceRootState = glassSourceRootState,
            showPrevState = showPrevState,
            showNextState = showNextState,
            showCloseState = showCloseState,
            showRingState = showRingState,
            wavyState = wavyState,
            compactState = compactState,
            accentColorState = accentColorState,
            paletteState = paletteState,
        )
    }

    @Composable
    private fun GlassScope.MiniButtonsRow(
        modifier: Modifier,
        btnSize: GlassButtonSize,
        showPrev: Boolean,
        showNext: Boolean,
        showClose: Boolean,
        showRing: Boolean,
        wavy: Boolean,
        isPlaying: Boolean,
        progressState: MutableFloatState,
        primaryContainer: Color,
        primaryContent: Color,
        ringColor: Color,
        secondaryContainer: Color,
        secondaryContent: Color,
        tintAlpha: Float,
        secondaryTintAlpha: Float,
        appearance: GlassAppearance,
        secondaryAppearance: GlassAppearance,
        onPrev: TransportAction?,
        onPlayToggle: TransportAction,
        onNext: TransportAction,
        onClose: TransportAction,
    ) {
        val ringBoxSize = btnSize.height + 10.dp
        val iconSize = if (btnSize == GlassButtonSize.ExtraSmall) 18.dp else 21.dp
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showPrev && onPrev != null) {
                GlassIconButton(
                    onClick = { onPrev.run() },
                    size = btnSize,
                    containerColor = secondaryContainer,
                    contentColor = secondaryContent,
                    tintAlpha = secondaryTintAlpha,
                    appearance = secondaryAppearance,
                ) {
                    Icon(
                        imageVector = MaterialGlassIcons.SkipPrevious,
                        contentDescription = "Previous",
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
            Box(
                modifier = Modifier.size(ringBoxSize),
                contentAlignment = Alignment.Center,
            ) {
                if (showRing) {
                    MiniProgressRing(
                        modifier = Modifier.fillMaxSize(),
                        progressState = progressState,
                        playing = isPlaying,
                        wavy = wavy,
                        ringColor = ringColor,
                        trackColor = ringColor.copy(alpha = 0.22f),
                    )
                }
                GlassIconButton(
                    onClick = { onPlayToggle.run() },
                    size = btnSize,
                    containerColor = primaryContainer,
                    contentColor = primaryContent,
                    tintAlpha = (tintAlpha + 0.18f).coerceIn(0.42f, 0.78f),
                    appearance = appearance,
                ) {
                    Icon(
                        imageVector = if (isPlaying) MaterialGlassIcons.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
            if (showNext) {
                GlassIconButton(
                    onClick = { onNext.run() },
                    size = btnSize,
                    containerColor = secondaryContainer,
                    contentColor = secondaryContent,
                    tintAlpha = secondaryTintAlpha,
                    appearance = secondaryAppearance,
                ) {
                    Icon(
                        imageVector = MaterialGlassIcons.SkipNext,
                        contentDescription = "Next",
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
            if (showClose) {
                GlassIconButton(
                    onClick = { onClose.run() },
                    size = btnSize,
                    containerColor = secondaryContainer,
                    contentColor = secondaryContent,
                    tintAlpha = secondaryTintAlpha,
                    appearance = secondaryAppearance,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
    }

    @Composable
    private fun MiniProgressRing(
        modifier: Modifier,
        progressState: MutableFloatState,
        playing: Boolean,
        wavy: Boolean,
        ringColor: Color,
        trackColor: Color,
    ) {
        val phaseState = if (playing && wavy) {
            val transition = rememberInfiniteTransition(label = "miniRingWave")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (PI * 2.0).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "miniRingPhase",
            )
        } else {
            null
        }
        val wavePath = remember { Path() }
        val density = LocalDensity.current
        val strokePx = with(density) { 2.4.dp.toPx() }
        val waveAmpPx = with(density) { 1.0.dp.toPx() }
        val stroke = remember(strokePx) {
            Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
        Canvas(modifier = modifier) {
            val inset = strokePx / 2f + waveAmpPx + 0.5.dp.toPx()
            val radius = (minOf(size.width, size.height) / 2f - inset).coerceAtLeast(1f)
            val cx = size.width / 2f
            val cy = size.height / 2f
            val p = progressState.floatValue.coerceIn(0f, 1f)
            val sweep = 360f * p
            drawCircle(
                color = trackColor,
                radius = radius,
                center = Offset(cx, cy),
                style = stroke,
            )
            if (sweep > 1.5f) {
                val effectiveAmp = if (playing && wavy && sweep > 12f) {
                    waveAmpPx * ((sweep - 12f) / 28f).coerceAtMost(1f)
                } else {
                    0f
                }
                if (effectiveAmp > 0.05f) {
                    val phase = phaseState?.value ?: 0f
                    wavePath.rewind()
                    val waves = 10
                    val taperDeg = if (sweep < 358f) minOf(12f, sweep * 0.25f) else 0f
                    var d = 0f
                    var first = true
                    while (true) {
                        val last = d >= sweep
                        val deg = if (last) sweep else d
                        val rad = (deg - 90f) * (PI / 180.0)
                        val endFactor = if (taperDeg > 0f) {
                            minOf(1f, minOf(deg, sweep - deg) / taperDeg)
                        } else {
                            1f
                        }
                        val r = radius + effectiveAmp * endFactor * sin(waves * deg * (PI / 180.0) - phase).toFloat()
                        val x = cx + r * cos(rad).toFloat()
                        val y = cy + r * sin(rad).toFloat()
                        if (first) {
                            wavePath.moveTo(x, y)
                            first = false
                        } else {
                            wavePath.lineTo(x, y)
                        }
                        if (last) break
                        d += 4f
                    }
                    drawPath(path = wavePath, color = ringColor, style = stroke)
                } else {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = stroke,
                    )
                }
            }
        }
    }

    @JvmStatic
    fun attachMiniButtonsLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL,
        )
}
