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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * - [createMiniButtons] hosts compact [GlassIconButton]s (play/pause, next, close) for `PlayerMiniView`.
 */
object MaterialGlassMediaControlsHost {

    class TransportController internal constructor(
        val view: ComposeView,
        private val playing: MutableState<Boolean>,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            playing.value = isPlaying
        }

        fun invalidateBackdrop() {
            view.invalidate()
        }
    }

    class MiniButtonsController internal constructor(
        val view: ComposeView,
        private val playing: MutableState<Boolean>,
    ) {
        fun updatePlaying(isPlaying: Boolean) {
            playing.value = isPlaying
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
    ): TransportController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val playingState = mutableStateOf(false)
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassMediaControlsDefaults.Height)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val bgColor = remember(version) {
                        Theme.getColor(Theme.key_dialogBackground)
                    }
                    GlassScope(
                        modifier = Modifier
                            .width(296.dp)
                            .height(GlassMediaControlsDefaults.Height + 16.dp),
                        appearance = appearance,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            fallbackColor = bgColor,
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
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
                        }
                    }
                }
            }
        }
        return TransportController(composeView, playingState)
    }

    @JvmStatic
    fun createMiniButtons(
        parent: ViewGroup,
        backdropRoot: View?,
        onPlayToggle: TransportAction,
        onNext: TransportAction,
        onClose: TransportAction,
    ): MiniButtonsController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val playingState = mutableStateOf(false)
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassButtonSize.Small.height)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val scheme = MaterialTheme.colorScheme
                    val bgColor = remember(version) {
                        Theme.getColor(Theme.key_windowBackgroundWhite)
                    }
                    GlassScope(
                        modifier = Modifier
                            .width(136.dp)
                            .height(48.dp),
                        appearance = appearance,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            fallbackColor = bgColor,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassIconButton(
                                onClick = { onPlayToggle.run() },
                                size = GlassButtonSize.Small,
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                                tintAlpha = tintAlpha,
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
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next")
                            }
                            GlassIconButton(
                                onClick = { onClose.run() },
                                size = GlassButtonSize.Small,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        }
                    }
                }
            }
        }
        return MiniButtonsController(composeView, playingState)
    }

    @JvmStatic
    fun attachMiniButtonsLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL,
        )
}
