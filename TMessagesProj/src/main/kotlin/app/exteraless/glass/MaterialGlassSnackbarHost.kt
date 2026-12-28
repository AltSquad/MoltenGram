package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
        val view: View,
        private val composeView: ComposeView,
        private val visible: MutableState<Boolean>,
        private val message: MutableState<String>,
        private val actionLabel: MutableState<String?>,
        private val backdropTick: MutableIntState,
    ) {
        internal var detached: Boolean = false
            private set

        fun show(text: String, action: String?) {
            if (detached) return
            view.visibility = View.VISIBLE
            if (message.value != text) message.value = text
            if (actionLabel.value != action) actionLabel.value = action
            if (!visible.value) visible.value = true
            invalidateBackdrop()
        }

        fun hide() {
            if (detached) return
            if (visible.value) visible.value = false
        }

        fun invalidateBackdrop() {
            if (detached || !view.isAttachedToWindow) return
            GlassBackdropCapture.invalidate(composeView)
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }

        fun detach() {
            if (detached) return
            detached = true
            if (visible.value) visible.value = false
            view.visibility = View.GONE
            (view.parent as? ViewGroup)?.removeView(view)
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
        if (msg.isEmpty() || !ensureComposeOwners(parent)) {
            return null
        }
        val visibleState = mutableStateOf(false)
        val messageState = mutableStateOf(msg)
        val actionState = mutableStateOf<String?>(initialActionLabel?.toString()?.trim()?.takeIf { it.isNotEmpty() })
        val backdropTick = mutableIntStateOf(0)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
        }

        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        }
        val controller = Controller(wrapper, composeView, visibleState, messageState, actionState, backdropTick)
        composeView.setContent {
            val version = rememberGlassConfigVersion()
            MoltenMaterialGlassTheme(version = version) {
                val dark = remember(version) { Theme.isCurrentThemeDark() }
                val scheme = MaterialTheme.colorScheme
                val appearance = remember(version) {
                    currentGlassAppearance(GlassSnackbarDefaults.MinHeight, isSwitch = true)
                }
                val tintAlpha = remember(version) {
                    currentGlassTintAlpha(GlassSnackbarDefaults.TintAlpha)
                }
                val containerColor = remember(version, dark, scheme) {
                    currentGlassSurfaceTint(dark, scheme)
                }
                val contentColor = remember(version, scheme, containerColor) {
                    currentGlassSurfaceContentColor(scheme, containerColor)
                }
                val actionContainer = remember(version, scheme) {
                    applyGlassTint(scheme.primary)
                }
                val actionContent = remember(version, scheme, actionContainer) {
                    currentGlassSurfaceContentColor(scheme, actionContainer)
                }
                val snackbarColors = GlassSnackbarDefaults.colors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                    actionContainerColor = actionContainer,
                    actionContentColor = actionContent,
                )
                val backdropModifier = remember(backdropTick) {
                    Modifier.drawBehind {
                        @Suppress("UNUSED_EXPRESSION")
                        backdropTick.intValue
                    }
                }
                GlassScope(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 128.dp),
                    appearance = appearance,
                    drawBackdropToScreen = false,
                ) {
                    GlassCapturedBackdrop(
                        hostView = composeView,
                        backdropRoot = backdropRoot,
                        modifier = backdropModifier,
                        fallbackColorProvider = { Theme.getColor(Theme.key_windowBackgroundWhite) },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 128.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        GlassSnackbar(
                            visible = visibleState.value,
                            message = messageState.value,
                            onDismiss = {
                                if (!controller.detached) {
                                    visibleState.value = false
                                    onDismiss?.run()
                                }
                            },
                            actionLabel = actionState.value,
                            onAction = {
                                if (!controller.detached) {
                                    onAction?.run()
                                }
                            },
                            colors = snackbarColors,
                            appearance = appearance,
                            tintAlpha = tintAlpha,
                        )
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ),
        )
        return controller
    }

    @JvmStatic
    fun defaultParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        )
}
