package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassButton
import dev.supergooey.materialglass.components.GlassButtonDefaults
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassButton] inside [InlineGlass] to
 * `ButtonWithCounterView` when MaterialGlass (Compose) is enabled on Android 14+.
 * Falls back transparently to legacy drawing during loading animations or rich spanned content.
 */
object MaterialGlassButtonHost {

    const val TAG = "MG_COMPOSE_BUTTON"

    private class StateHolder {
        val label: MutableState<String> = mutableStateOf("")
        val subLabel: MutableState<String> = mutableStateOf("")
        val filled: MutableState<Boolean> = mutableStateOf(true)
        val neutral: MutableState<Boolean> = mutableStateOf(false)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
        val compact: MutableState<Boolean> = mutableStateOf(false)
    }

    private val states = WeakHashMap<View, StateHolder>()

    @JvmStatic
    fun isActive(button: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val host = findHost(button) ?: return false
        if (host.visibility != View.VISIBLE || !host.isAttachedToWindow || host.width <= 0 || host.height <= 0) {
            return false
        }
        val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow && compose.width > 0 && compose.height > 0
    }

    @JvmStatic
    fun sync(
        button: FrameLayout,
        label: CharSequence?,
        subLabel: CharSequence?,
        filled: Boolean,
        neutral: Boolean,
        enabled: Boolean,
        visible: Boolean,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val textStr = label?.toString()?.trim().orEmpty()
        val existing = findHost(button)
        if (!composeEnabled || !visible || textStr.isEmpty() || !ensureComposeOwners(button)) {
            existing?.visibility = View.GONE
            return false
        }
        val host = existing ?: createHost(button)
        val state = states.getOrPut(host) { StateHolder() }
        state.label.value = textStr
        state.subLabel.value = subLabel?.toString()?.trim().orEmpty()
        state.filled.value = filled
        state.neutral.value = neutral
        state.enabled.value = enabled
        val buttonHeight = if (button.height > 0) button.height else button.measuredHeight
        state.compact.value = buttonHeight in 1..AndroidUtilities.dp(36f)
        host.visibility = View.VISIBLE
        ensureSizedToParent(button, host)
        return true
    }

    private fun ensureSizedToParent(button: ViewGroup, host: View) {
        val pw = button.width
        val ph = button.height
        if (pw <= 0 || ph <= 0) {
            return
        }
        if (host.width != pw
            || host.height != ph
            || host.measuredWidth != pw
            || host.measuredHeight != ph
            || host.isLayoutRequested
        ) {
            val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView
            if (compose == null
                || !host.isAttachedToWindow
                || !compose.isAttachedToWindow
                || compose.windowToken == null
                || !compose.rootView.isAttachedToWindow
                || (!ensureComposeOwners(compose) && compose.findViewTreeLifecycleOwner() == null)
            ) {
                if (!host.isLayoutRequested) {
                    host.requestLayout()
                }
                return
            }
            host.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, pw, ph)
        }
    }

    private fun findHost(parent: FrameLayout): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (TAG == child.tag) {
                return child
            }
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(button: FrameLayout): View {
        val state = StateHolder()
        val wrapper = GlassGuardFrameLayout(button.context).apply {
            tag = TAG
            states[this] = state
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(button.context).apply {
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val buttonSize = if (state.compact.value) GlassButtonSize.ExtraSmall else GlassButtonSize.Small
                    val appearance = remember(version, buttonSize) {
                        currentGlassAppearance(buttonSize.height, isSwitch = true)
                    }
                    val isNeutral = state.neutral.value
                    val isAccent = state.filled.value && !isNeutral
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassButtonDefaults.TintAlpha)
                    }
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val containerColor = remember(version, dark, scheme, isAccent, isNeutral) {
                        when {
                            isAccent -> applyGlassTint(scheme.primary)
                            isNeutral -> currentGlassNeutralSurfaceTint(dark, scheme)
                            else -> currentGlassSurfaceTint(dark, scheme)
                        }
                    }
                    val contentColor = remember(version, dark, scheme, containerColor, tintAlpha, isAccent, isNeutral) {
                        val backdrop = if (dark) Color(0xFF141416) else Color.White
                        val effectiveBg = lerp(backdrop, containerColor, tintAlpha.coerceIn(0f, 1f))
                        when {
                            isAccent || tintAlpha < 0.50f -> {
                                if (effectiveBg.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            }
                            isNeutral -> currentGlassNeutralContentColor(dark, scheme, containerColor)
                            else -> currentGlassSurfaceContentColor(scheme, containerColor)
                        }
                    }
                    val colors = GlassButtonDefaults.colors(
                        containerColor = containerColor,
                        contentColor = contentColor,
                    )
                    val contentPadding = if (state.compact.value) {
                        PaddingValues(horizontal = 12.dp)
                    } else {
                        GlassButtonDefaults.contentPadding(buttonSize)
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassButton(
                                onClick = { button.performClick() },
                                size = buttonSize,
                                enabled = state.enabled.value,
                                colors = colors,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                                contentPadding = contentPadding,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = state.label.value,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = state.subLabel.value
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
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
        button.clipChildren = false
        button.addView(
            wrapper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        button.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (wrapper.visibility == View.VISIBLE) {
                val h = button.height
                state.compact.value = h in 1..AndroidUtilities.dp(36f)
                ensureSizedToParent(button, wrapper)
            }
        }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        val h = button.height
                        state.compact.value = h in 1..AndroidUtilities.dp(36f)
                        ensureSizedToParent(button, wrapper)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        return wrapper
    }
}
