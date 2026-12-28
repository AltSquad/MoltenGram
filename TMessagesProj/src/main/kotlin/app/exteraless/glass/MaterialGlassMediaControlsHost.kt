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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.supergooey.materialglass.components.GlassButtonGroup
import dev.supergooey.materialglass.components.GlassButtonGroupColors
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.components.GlassIconButton
import dev.supergooey.materialglass.components.GlassMediaControls
import dev.supergooey.materialglass.components.GlassMediaControlsDefaults
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Live Compose `:materialglass` media controls built exclusively with real [GlassScope] +
 * offscreen cropped [GlassCapturedBackdrop] capture (zero flat fake glass drawables):
 * - [createTransportController] / [createSkipTransportController] host [GlassMediaControls]
 *   for `AudioPlayerAlert`.
 * - [createArtworkTransportController] hosts optical-glass [GlassMediaControls] plus optional
 *   shuffle/repeat [GlassIconButton]s over `PlayerSheet`'s `artworkBackdropView`.
 * - [createIconButtonController] hosts top-bar `collapse`/`more` and `like` [GlassIconButton]s.
 * - [createActionGroupController] hosts the bottom action island / [GlassButtonGroup].
 * - [createMiniPillBackdrop] and [createMiniButtons] host `PlayerMiniView`'s full-card glass pill
 *   and compact controls honoring `PlayerStyle.mini*`.
 */
object MaterialGlassMediaControlsHost {

    const val ICON_COLLAPSE = 0
    const val ICON_MORE = 1
    const val ICON_LIKE = 2

    private fun bumpTick(state: MutableIntState) {
        state.intValue = if (state.intValue == Int.MAX_VALUE) 0 else state.intValue + 1
    }

    private fun resolveArtworkAccent(accentArgb: Int, schemePrimary: Color): Color =
        if (accentArgb != 0) Color(accentArgb or 0xFF000000.toInt()) else schemePrimary

    /**
     * Optical tint opacity tuned for controls layered directly over full-bleed album art:
     * Clear (0) stays translucent so cover art refracts cleanly (~0.22–0.32 effective alpha at
     * default/low clarity), while Tinted (100) rises to a rich frosted tint (~0.55–0.70).
     */
    private fun currentArtworkTintAlpha(): Float {
        val t = LiquidGlassConfig.glassClarity.coerceIn(0, 100) / 100f
        return (0.22f + t * 0.46f).coerceIn(0.22f, 0.68f)
    }

    /**
     * Optical tint opacity tuned for the compact mini-player glass pill and controls so album
     * artwork/list content refracts visibly instead of reading as opaque tinted disks.
     */
    private fun currentMiniGlassTintAlpha(): Float {
        val t = LiquidGlassConfig.glassClarity.coerceIn(0, 100) / 100f
        return (0.24f + t * 0.44f).coerceIn(0.22f, 0.68f)
    }

    /**
     * Keeps a crisp specular bevel edge over busy artwork/backdrops without overriding an explicit
     * zero rim preference from Glass settings.
     */
    private fun currentOpticalGlassAppearance(height: androidx.compose.ui.unit.Dp): GlassAppearance {
        val base = currentGlassAppearance(height)
        if (LiquidGlassConfig.materialGlassRim <= 0) {
            return base
        }
        return base.copy(
            rimStrength = maxOf(base.rimStrength, 0.95f),
            rimFloor = maxOf(base.rimFloor, 0.16f),
            shadeStrength = maxOf(base.shadeStrength, 0.45f),
        )
    }

    private fun resolveOnArtworkAccent(
        accent: Color,
        effectiveAlpha: Float,
        onArtwork: Boolean,
    ): Color {
        if (onArtwork && effectiveAlpha < 0.50f) {
            return Color.White
        }
        return if (accent.luminance() > 0.55f) Color(0xFF101218) else Color.White
    }

    /**
     * [GlassGuardFrameLayout] variant that supports native long-press callback without consuming
     * `ACTION_DOWN` or breaking Compose [GlassIconButton] press squish, while preserving the
     * left-edge 40dp swipe-back guard.
     */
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
        private val scaleState: MutableFloatState,
        private val showModesState: MutableState<Boolean>,
        private val shuffleActiveState: MutableState<Boolean>,
        private val shuffleReversedState: MutableState<Boolean>,
        private val repeatModeState: MutableIntState,
        private val accentColorState: MutableIntState,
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

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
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
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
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

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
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
        private val backdropTick: MutableIntState,
        private val backdropRootState: MutableState<View?>,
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

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
            bumpTick(backdropTick)
            composeView.invalidate()
            view.invalidate()
        }
    }

    class MiniPillBackdropController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val backdropRootState: MutableState<View?>,
        private val backdropTick: MutableIntState,
        private val cornerRadiusDpState: MutableFloatState,
        private val morphProgressState: MutableFloatState,
    ) {
        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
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

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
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
        private val showPrevState: MutableState<Boolean>,
        private val showNextState: MutableState<Boolean>,
        private val showCloseState: MutableState<Boolean>,
        private val showRingState: MutableState<Boolean>,
        private val wavyState: MutableState<Boolean>,
        private val compactState: MutableState<Boolean>,
        private val accentColorState: MutableIntState,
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

        fun setBackdropRoot(root: View?) {
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun invalidateBackdrop() {
            if (!view.isAttachedToWindow) return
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
        onArtwork = false,
        useSkipIcons = false,
        alwaysShowSides = false,
        onPlayingChange = onPlayingChange,
        onReplay = onReplay,
        onForward = onForward,
        onShuffleToggle = null,
        onRepeatToggle = null,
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
        onArtwork = false,
        useSkipIcons = true,
        alwaysShowSides = true,
        onPlayingChange = onPlayingChange,
        onReplay = onPrevious,
        onForward = onNext,
        onShuffleToggle = null,
        onRepeatToggle = null,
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
    ): TransportController? = buildTransportController(
        parent = parent,
        backdropRoot = backdropRoot,
        onArtwork = true,
        useSkipIcons = true,
        alwaysShowSides = true,
        onPlayingChange = onPlayingChange,
        onReplay = onPrevious,
        onForward = onNext,
        onShuffleToggle = onShuffleToggle,
        onRepeatToggle = onRepeatToggle,
    )

    private fun buildTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onArtwork: Boolean,
        useSkipIcons: Boolean,
        alwaysShowSides: Boolean,
        onPlayingChange: PlayingToggle,
        onReplay: TransportAction,
        onForward: TransportAction,
        onShuffleToggle: TransportAction?,
        onRepeatToggle: TransportAction?,
    ): TransportController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val scaleState = mutableFloatStateOf(1f)
        val showModesState = mutableStateOf(onShuffleToggle != null && onRepeatToggle != null)
        val shuffleActiveState = mutableStateOf(false)
        val shuffleReversedState = mutableStateOf(false)
        val repeatModeState = mutableIntStateOf(0)
        val accentColorState = mutableIntStateOf(0)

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
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val safeScale = scaleState.floatValue.coerceIn(0.6f, 1.4f)
                    val appearance = remember(version, safeScale, onArtwork) {
                        val targetH = GlassMediaControlsDefaults.Height * safeScale
                        if (onArtwork) currentOpticalGlassAppearance(targetH) else currentGlassAppearance(targetH)
                    }
                    val modeAppearance = remember(version, onArtwork) {
                        if (onArtwork) currentOpticalGlassAppearance(GlassButtonSize.Small.height) else currentGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val tintAlpha = remember(version, onArtwork) {
                        if (onArtwork) currentArtworkTintAlpha() else currentGlassTintAlpha(0.75f)
                    }
                    val accent = resolveArtworkAccent(accentColorState.intValue, scheme.primary)
                    val playingContainer = if (onArtwork) {
                        lerp(accent, Color.White, 0.12f).copy(alpha = 0.92f)
                    } else {
                        accent
                    }
                    val onAccent = resolveOnArtworkAccent(
                        accent = playingContainer,
                        effectiveAlpha = playingContainer.alpha * tintAlpha,
                        onArtwork = onArtwork,
                    )
                    val sideContainer = if (onArtwork) {
                        lerp(scheme.surfaceContainerHigh, Color.White, 0.14f).copy(alpha = 0.78f)
                    } else {
                        currentGlassNeutralSurfaceTint(dark, scheme)
                    }
                    val pausedContainer = if (onArtwork) {
                        lerp(scheme.surfaceContainerHighest, accent, 0.22f).copy(alpha = 0.84f)
                    } else {
                        sideContainer
                    }
                    val sideContent = if (onArtwork) {
                        resolveOnArtworkAccent(sideContainer, sideContainer.alpha * tintAlpha, true)
                    } else {
                        currentGlassNeutralContentColor(dark, scheme, sideContainer)
                    }
                    val pausedContent = if (onArtwork) {
                        resolveOnArtworkAccent(pausedContainer, pausedContainer.alpha * tintAlpha, true)
                    } else {
                        sideContent
                    }
                    val colors = GlassMediaControlsDefaults.colors(
                        sideContainerColor = sideContainer,
                        sideContentColor = sideContent,
                        pausedContainerColor = pausedContainer,
                        pausedContentColor = pausedContent,
                        playingContainerColor = playingContainer,
                        playingContentColor = onAccent,
                    )
                    val replayVec = if (useSkipIcons) Icons.Filled.SkipPrevious else Icons.Filled.Replay10
                    val forwardVec = if (useSkipIcons) Icons.Filled.SkipNext else Icons.Filled.Forward10
                    val replayDesc = if (useSkipIcons) "Previous" else "Replay 10 seconds"
                    val forwardDesc = if (useSkipIcons) "Next" else "Forward 10 seconds"
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember(onArtwork) {
                        {
                            if (onArtwork) 0xFF101218.toInt() else Theme.getColor(Theme.key_player_background)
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
                        )
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            if (showModesState.value && onShuffleToggle != null && onRepeatToggle != null) {
                                val shuffleOn = shuffleActiveState.value || shuffleReversedState.value
                                val repeatMode = repeatModeState.intValue
                                val repeatOn = repeatMode == 1 || repeatMode == 2
                                            val activeContainer = accent.copy(alpha = 0.90f)
                                val activeContent = resolveOnArtworkAccent(
                                    accent = activeContainer,
                                    effectiveAlpha = activeContainer.alpha * tintAlpha,
                                    onArtwork = onArtwork,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    GlassIconButton(
                                        onClick = { onShuffleToggle.run() },
                                        size = GlassButtonSize.Small,
                                        containerColor = if (shuffleOn) activeContainer else sideContainer,
                                        contentColor = if (shuffleOn) activeContent else sideContent,
                                        tintAlpha = tintAlpha,
                                        appearance = modeAppearance,
                                    ) {
                                        Icon(
                                            imageVector = if (shuffleReversedState.value) Icons.Filled.SwapHoriz else Icons.Filled.Shuffle,
                                            contentDescription = "Shuffle",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Box(contentAlignment = Alignment.Center) {
                                        GlassIconButton(
                                            onClick = { onRepeatToggle.run() },
                                            size = GlassButtonSize.Small,
                                            containerColor = if (repeatOn) activeContainer else sideContainer,
                                            contentColor = if (repeatOn) activeContent else sideContent,
                                            tintAlpha = tintAlpha,
                                            appearance = modeAppearance,
                                        ) {
                                            Icon(
                                                imageVector = if (repeatMode == 2) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                                contentDescription = "Repeat",
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        if (repeatMode == 2) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .offset(x = 2.dp, y = (-2).dp)
                                                    .size(14.dp)
                                                    .background(Color.White, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "1",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF101218),
                                                    lineHeight = 9.sp,
                                                )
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
            scaleState = scaleState,
            showModesState = showModesState,
            shuffleActiveState = shuffleActiveState,
            shuffleReversedState = shuffleReversedState,
            repeatModeState = repeatModeState,
            accentColorState = accentColorState,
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
    ): IconButtonController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val activeState = mutableStateOf(false)
        val accentColorState = mutableIntStateOf(0)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)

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
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentOpticalGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val tintAlpha = remember(version) {
                        currentArtworkTintAlpha()
                    }
                    val active = activeState.value
                    val accent = resolveArtworkAccent(accentColorState.intValue, scheme.primary)
                    val containerColor = if (active && iconType == ICON_LIKE) {
                        lerp(accent, Color.White, 0.12f).copy(alpha = 0.90f)
                    } else {
                        lerp(scheme.surfaceContainerHigh, Color.White, 0.14f).copy(alpha = 0.76f)
                    }
                    val contentColor = if (active && iconType == ICON_LIKE) {
                        resolveOnArtworkAccent(accent, containerColor.alpha * tintAlpha, true)
                    } else {
                        resolveOnArtworkAccent(containerColor, containerColor.alpha * tintAlpha, true)
                    }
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

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColor = 0xFF101218.toInt(),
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
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
        )
    }

    @JvmStatic
    @JvmOverloads
    fun createActionGroupController(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionCallback,
        onActionLongClick: ActionCallback? = null,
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
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)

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
                    val scheme = MaterialTheme.colorScheme
                    val actions = actionsState.value
                    val island = islandState.value
                    val targetHeight = if (island) 52.dp else GlassButtonSize.Medium.height
                    val appearance = remember(version, targetHeight) {
                        currentOpticalGlassAppearance(targetHeight)
                    }
                    val tintAlpha = remember(version) {
                        currentArtworkTintAlpha()
                    }
                    val accent = resolveArtworkAccent(accentColorState.intValue, scheme.primary)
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

                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRootState.value,
                            modifier = backdropModifier,
                            fallbackColor = 0xFF101218.toInt(),
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (actions.isNotEmpty()) {
                                if (island) {
                                    val islandContainer = lerp(scheme.surfaceContainerHigh, Color.White, 0.12f).copy(alpha = 0.76f)
                                    val islandContent = resolveOnArtworkAccent(islandContainer, islandContainer.alpha * tintAlpha, true)
                                    ActionIslandRow(
                                        actions = actions,
                                        checkedList = checkedList,
                                        accent = accent,
                                        containerColor = islandContainer,
                                        contentColor = islandContent,
                                        tintAlpha = tintAlpha,
                                        appearance = appearance,
                                        onAction = onAction,
                                        onActionLongClick = onActionLongClick,
                                    )
                                } else {
                                    val groupContainer = lerp(scheme.surfaceContainerHigh, Color.White, 0.12f).copy(alpha = 0.76f)
                                    val groupContent = resolveOnArtworkAccent(groupContainer, groupContainer.alpha * tintAlpha, true)
                                    val checkedContainer = lerp(accent, Color.White, 0.12f).copy(alpha = 0.90f)
                                    val checkedContent = resolveOnArtworkAccent(
                                        accent = checkedContainer,
                                        effectiveAlpha = checkedContainer.alpha * tintAlpha,
                                        onArtwork = true,
                                    )
                                    GlassButtonGroup(
                                        checked = checkedList,
                                        onCheckedChange = { idx, _ ->
                                            if (idx in actions.indices) {
                                                onAction.onAction(actions[idx])
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        size = GlassButtonSize.Medium,
                                        role = Role.Button,
                                        colors = GlassButtonGroupColors(
                                            containerColor = groupContainer,
                                            contentColor = groupContent,
                                            checkedContainerColor = checkedContainer,
                                            checkedContentColor = checkedContent,
                                        ),
                                        appearance = appearance,
                                        gap = 4.dp,
                                        tintAlpha = tintAlpha,
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                    ) { idx ->
                                        val id = actions[idx]
                                        val active = checkedList[idx]
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = actionIcon(id, active),
                                                contentDescription = id,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            if (id == "sleep" && active) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .offset(x = 4.dp, y = (-3).dp)
                                                        .size(6.dp)
                                                        .background(checkedContent, CircleShape),
                                                )
                                            }
                                        }
                                    }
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
            backdropTick = backdropTick,
            backdropRootState = backdropRootState,
        )
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun GlassScope.ActionIslandRow(
        actions: List<String>,
        checkedList: List<Boolean>,
        accent: Color,
        containerColor: Color,
        contentColor: Color,
        tintAlpha: Float,
        appearance: GlassAppearance,
        onAction: ActionCallback,
        onActionLongClick: ActionCallback?,
    ) {
        val itemSize = if (actions.size > 5) 38.dp else 44.dp
        val gap = if (actions.size > 5) 2.dp else 4.dp
        val activeContainer = accent.copy(alpha = (0.28f + tintAlpha * 0.56f).coerceIn(0.28f, 0.70f))
        val activeContent = resolveOnArtworkAccent(accent, activeContainer.alpha, true)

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
                            if (active) Modifier.background(activeContainer, CircleShape) else Modifier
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
        "speed" -> Icons.Filled.Speed
        "lyrics" -> Icons.Filled.Lyrics
        "playlist" -> Icons.Filled.PlaylistAdd
        "sleep" -> Icons.Filled.Bedtime
        "queue" -> Icons.Filled.QueueMusic
        "share" -> Icons.Filled.Share
        "like" -> if (active) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder
        else -> Icons.Filled.QueueMusic
    }

    @JvmStatic
    fun createMiniPillBackdrop(
        parent: ViewGroup,
        backdropRoot: View?,
    ): MiniPillBackdropController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val backdropTick = mutableIntStateOf(0)
        val cornerRadiusDpState = mutableFloatStateOf(29f)
        val morphProgressState = mutableFloatStateOf(0f)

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
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentOpticalGlassAppearance(58.dp)
                    }
                    val tintAlpha = remember(version) {
                        currentMiniGlassTintAlpha()
                    }
                    val baseTint = remember(version, dark, scheme) {
                        currentGlassNeutralSurfaceTint(dark, scheme)
                    }
                    val morph = morphProgressState.floatValue.coerceIn(0f, 1f)
                    val baseCornerDp = cornerRadiusDpState.floatValue.coerceAtLeast(0f)
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }
                    val backdropFallback = remember {
                        { Theme.getColor(Theme.key_windowBackgroundWhite) }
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
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize(),
                            contentAlignment = Alignment.CenterStart,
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
                                            placeable.placeRelative(0, 0)
                                        }
                                    }
                                    .fillMaxHeight()
                                    .glass(
                                        corners = GlassCorners(
                                            (baseCornerDp + (29f - baseCornerDp) * morph).dp
                                        ),
                                        tint = baseTint.copy(alpha = baseTint.alpha * tintAlpha),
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
            backdropTick = backdropTick,
            cornerRadiusDpState = cornerRadiusDpState,
            morphProgressState = morphProgressState,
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
    ): MiniButtonsController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val progressState = mutableFloatStateOf(0f)
        val backdropTick = mutableIntStateOf(0)
        val backdropRootState = mutableStateOf<View?>(backdropRoot)
        val showPrevState = mutableStateOf(false)
        val showNextState = mutableStateOf(true)
        val showCloseState = mutableStateOf(true)
        val showRingState = mutableStateOf(true)
        val wavyState = mutableStateOf(true)
        val compactState = mutableStateOf(false)
        val accentColorState = mutableIntStateOf(0)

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
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val btnSize = if (compactState.value) GlassButtonSize.ExtraSmall else GlassButtonSize.Small
                    val appearance = remember(version, btnSize) {
                        currentOpticalGlassAppearance(btnSize.height)
                    }
                    val tintAlpha = remember(version) {
                        currentMiniGlassTintAlpha()
                    }
                    val accent = resolveArtworkAccent(accentColorState.intValue, scheme.primary)
                    val playTint = lerp(if (dark) Color.White else accent, accent, 0.70f).copy(alpha = 0.78f)
                    val effectivePlayAlpha = playTint.alpha * tintAlpha
                    val playContent = if (effectivePlayAlpha < 0.45f) {
                        if (dark) Color.White else Color(0xFF14161A)
                    } else if (accent.luminance() > 0.55f) {
                        Color(0xFF101218)
                    } else {
                        Color.White
                    }
                    val secondaryContainer = if (dark) {
                        lerp(scheme.surfaceContainerHigh, Color.White, 0.12f).copy(alpha = 0.68f)
                    } else {
                        lerp(Color.White, scheme.surfaceContainerHigh, 0.14f).copy(alpha = 0.72f)
                    }
                    val secondaryContent = if (secondaryContainer.alpha * tintAlpha < 0.44f) {
                        if (dark) Color.White else Color(0xFF14161A)
                    } else if (secondaryContainer.luminance() > 0.45f) {
                        Color(0xFF101218)
                    } else {
                        Color.White
                    }
                    val count = 1 +
                        (if (showPrevState.value && onPrev != null) 1 else 0) +
                        (if (showNextState.value) 1 else 0) +
                        (if (showCloseState.value) 1 else 0)
                    val slotDp = if (compactState.value) 38.dp else 44.dp
                    val gapDp = 4.dp
                    val rowWidth = slotDp * count + gapDp * (count - 1) + 12.dp
                    val rowHeight = if (compactState.value) 46.dp else 52.dp
                    val boxModifier = Modifier
                        .width(rowWidth)
                        .height(rowHeight)
                    val currentBackdrop = backdropRootState.value
                    val backdropModifier = remember(backdropTick) {
                        Modifier.drawBehind {
                            @Suppress("UNUSED_EXPRESSION")
                            backdropTick.intValue
                        }
                    }

                    if (currentBackdrop == null) {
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
                                ringColor = if (dark) Color.White else accent,
                                secondaryContainer = secondaryContainer,
                                secondaryContent = secondaryContent,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                                onPrev = onPrev,
                                onPlayToggle = onPlayToggle,
                                onNext = onNext,
                                onClose = onClose,
                            )
                        }
                    } else {
                        GlassScope(
                            modifier = boxModifier,
                            appearance = appearance,
                            drawBackdropToScreen = false,
                        ) {
                            GlassCapturedBackdrop(
                                hostView = this@apply,
                                backdropRoot = currentBackdrop,
                                modifier = backdropModifier,
                                fallbackColor = android.graphics.Color.TRANSPARENT,
                            )
                            MiniButtonsRow(
                                modifier = Modifier.fillMaxSize(),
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
                                ringColor = if (dark) Color.White else accent,
                                secondaryContainer = secondaryContainer,
                                secondaryContent = secondaryContent,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                                onPrev = onPrev,
                                onPlayToggle = onPlayToggle,
                                onNext = onNext,
                                onClose = onClose,
                            )
                        }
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
            showPrevState = showPrevState,
            showNextState = showNextState,
            showCloseState = showCloseState,
            showRingState = showRingState,
            wavyState = wavyState,
            compactState = compactState,
            accentColorState = accentColorState,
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
        appearance: GlassAppearance,
        onPrev: TransportAction?,
        onPlayToggle: TransportAction,
        onNext: TransportAction,
        onClose: TransportAction,
    ) {
        val ringBoxSize = btnSize.height + 6.dp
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
                    tintAlpha = tintAlpha,
                    appearance = appearance,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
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
                    tintAlpha = tintAlpha,
                    appearance = appearance,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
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
                    tintAlpha = tintAlpha,
                    appearance = appearance,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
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
                    tintAlpha = tintAlpha,
                    appearance = appearance,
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
        val phase = if (playing && wavy) {
            val transition = rememberInfiniteTransition(label = "miniRingWave")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (PI * 2.0).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "miniRingPhase",
            ).value
        } else {
            0f
        }
        val wavePath = remember { Path() }
        val strokePx = with(LocalDensity.current) { 2.4.dp.toPx() }
        val stroke = remember(strokePx) {
            Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
        Canvas(modifier = modifier) {
            val inset = strokePx / 2f + 0.5.dp.toPx()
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
                    1.0.dp.toPx() * ((sweep - 12f) / 28f).coerceAtMost(1f)
                } else {
                    0f
                }
                if (effectiveAmp > 0.05f) {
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
