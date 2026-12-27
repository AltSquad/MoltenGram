package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.components.GlassIconButton
import dev.supergooey.materialglass.components.GlassMediaControls
import dev.supergooey.materialglass.components.GlassMediaControlsDefaults
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.ui.ActionBar.Theme

/**
 * Live Compose `:materialglass` media controls:
 * - [createTransportController] hosts morphing [GlassMediaControls] (play/pause + replay/forward 10s)
 *   for full player sheets (`AudioPlayerAlert`).
 * - [createArtworkTransportController] hosts translucent white liquid-glass [GlassMediaControls]
 *   directly over full-bleed album artwork (`PlayerSheet`), refracting [backdropRoot].
 * - [createMiniButtons] hosts compact [GlassIconButton]s (play/pause, next, close) for `PlayerMiniView`.
 */
object MaterialGlassMediaControlsHost {

    class TransportController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val playing: MutableState<Boolean>,
        private val backdropTick: MutableIntState,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            playing.value = isPlaying
        }

        fun invalidateBackdrop() {
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }
    }

    class MiniButtonsController internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val playing: MutableState<Boolean>,
        private val backdropTick: MutableIntState,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            playing.value = isPlaying
        }

        fun invalidateBackdrop() {
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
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
        onPlayingChange = onPlayingChange,
        onReplay = onReplay,
        onForward = onForward,
    )

    @JvmStatic
    fun createArtworkTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayingChange: PlayingToggle,
        onReplay: TransportAction,
        onForward: TransportAction,
    ): TransportController? = buildTransportController(
        parent = parent,
        backdropRoot = backdropRoot,
        onArtwork = true,
        onPlayingChange = onPlayingChange,
        onReplay = onReplay,
        onForward = onForward,
    )

    private fun buildTransportController(
        parent: ViewGroup,
        backdropRoot: View?,
        onArtwork: Boolean,
        onPlayingChange: PlayingToggle,
        onReplay: TransportAction,
        onForward: TransportAction,
    ): TransportController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val backdropTick = mutableIntStateOf(0)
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
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassMediaControlsDefaults.Height)
                    }
                    val rawTintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val colors = if (onArtwork) {
                        GlassMediaControlsDefaults.colors(
                            sideContainerColor = Color.White,
                            sideContentColor = Color.White,
                            pausedContainerColor = Color.White,
                            pausedContentColor = Color.White,
                            playingContainerColor = Color.White,
                            playingContentColor = Color.White,
                        )
                    } else {
                        GlassMediaControlsDefaults.colors()
                    }
                    val tintAlpha = if (onArtwork) {
                        (rawTintAlpha * 0.42f).coerceIn(0.16f, 0.30f)
                    } else {
                        rawTintAlpha
                    }
                    GlassScope(
                        modifier = Modifier
                            .width(296.dp)
                            .height(GlassMediaControlsDefaults.Height + 16.dp),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            modifier = Modifier.drawBehind {
                                // Read tick in draw phase so artwork/drag changes re-record contentLayer.
                                @Suppress("UNUSED_EXPRESSION")
                                backdropTick.intValue
                            },
                            fallbackColorProvider = {
                                if (onArtwork) 0xFF101218.toInt() else Theme.getColor(Theme.key_dialogBackground)
                            },
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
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
        return TransportController(wrapper, composeView, playingState, backdropTick)
    }

    @JvmStatic
    fun createMiniButtons(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayToggle: TransportAction,
        onNext: TransportAction,
        onClose: TransportAction,
    ): MiniButtonsController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !ensureComposeOwners(parent)) {
            return null
        }
        val playingState = mutableStateOf(false)
        val backdropTick = mutableIntStateOf(0)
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
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val rawTintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val playTintAlpha = (rawTintAlpha * 0.85f).coerceIn(0.45f, 0.78f)
                    val secondaryTintAlpha = if (dark) 0.16f else 0.35f
                    val scheme = MaterialTheme.colorScheme
                    val secondaryContainer = if (dark) Color.White else scheme.surfaceContainerHighest
                    GlassScope(
                        modifier = Modifier
                            .width(136.dp)
                            .height(48.dp),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            modifier = Modifier.drawBehind {
                                @Suppress("UNUSED_EXPRESSION")
                                backdropTick.intValue
                            },
                            fallbackColorProvider = {
                                Theme.getColor(Theme.key_windowBackgroundWhite)
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassIconButton(
                                onClick = { onPlayToggle.run() },
                                size = GlassButtonSize.Small,
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                                tintAlpha = playTintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(
                                    imageVector = if (playingState.value) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (playingState.value) "Pause" else "Play",
                                )
                            }
                            GlassIconButton(
                                onClick = { onNext.run() },
                                size = GlassButtonSize.Small,
                                containerColor = secondaryContainer,
                                contentColor = scheme.onSurface,
                                tintAlpha = secondaryTintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next")
                            }
                            GlassIconButton(
                                onClick = { onClose.run() },
                                size = GlassButtonSize.Small,
                                containerColor = secondaryContainer,
                                contentColor = scheme.onSurface,
                                tintAlpha = secondaryTintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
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
        return MiniButtonsController(wrapper, composeView, playingState, backdropTick)
    }

    @JvmStatic
    fun attachMiniButtonsLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL,
        )
}
