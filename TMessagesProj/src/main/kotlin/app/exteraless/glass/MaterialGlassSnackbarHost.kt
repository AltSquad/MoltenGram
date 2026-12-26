package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassSnackbar
import dev.supergooey.materialglass.components.GlassSnackbarDefaults
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.ui.ActionBar.Theme

/**
 * Live Compose `:materialglass` [GlassSnackbar] overlay attached to a `Bulletin`'s layout when
 * MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSnackbarHost {

    class Controller internal constructor(
        val view: ComposeView,
        private val visible: MutableState<Boolean>,
        private val message: MutableState<String>,
        private val actionLabel: MutableState<String?>,
    ) {
        fun show(text: String, action: String?) {
            message.value = text
            actionLabel.value = action
            visible.value = true
        }

        fun hide() {
            visible.value = false
        }
    }

    fun interface ActionCallback {
        fun run()
    }

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View?,
        initialMessage: CharSequence?,
        initialActionLabel: CharSequence?,
        onAction: ActionCallback?,
        onDismiss: ActionCallback?,
    ): Controller? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val msg = initialMessage?.toString()?.trim().orEmpty()
        if (msg.isEmpty()) {
            return null
        }
        val visibleState = mutableStateOf(false)
        val messageState = mutableStateOf(msg)
        val actionState = mutableStateOf<String?>(initialActionLabel?.toString()?.trim()?.takeIf { it.isNotEmpty() })

        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSnackbarDefaults.MinHeight)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val fallbackBg = remember(version) {
                        Theme.getColor(Theme.key_windowBackgroundWhite)
                    }
                    GlassScope(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                        appearance = appearance,
                    ) {
                        if (visibleState.value) {
                            GlassCapturedBackdrop(
                                hostView = this@apply,
                                backdropRoot = backdropRoot,
                                fallbackColor = fallbackBg,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            GlassSnackbar(
                                visible = visibleState.value,
                                message = messageState.value,
                                onDismiss = {
                                    visibleState.value = false
                                    onDismiss?.run()
                                },
                                actionLabel = actionState.value,
                                onAction = { onAction?.run() },
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
                        }
                    }
                }
            }
        }
        return Controller(composeView, visibleState, messageState, actionState)
    }

    @JvmStatic
    fun defaultParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        )
}
