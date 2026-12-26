package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassButton
import dev.supergooey.materialglass.components.GlassButtonDefaults
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.Components.LayoutHelper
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
    }

    private val states = WeakHashMap<View, StateHolder>()

    @JvmStatic
    fun isActive(button: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val host = findHost(button) ?: return false
        return host.visibility == View.VISIBLE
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
        if (!composeEnabled || !visible || textStr.isEmpty()) {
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
        host.visibility = View.VISIBLE
        return true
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
        return ComposeView(button.context).apply {
            tag = TAG
            states[this] = state
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassButtonSize.Small.height, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val colors = if (state.filled.value && !state.neutral.value) {
                        GlassButtonDefaults.accentColors()
                    } else {
                        GlassButtonDefaults.colors()
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassButton(
                                onClick = { button.performClick() },
                                size = GlassButtonSize.Small,
                                enabled = state.enabled.value,
                                colors = colors,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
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
            button.clipChildren = false
            button.addView(this, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        }
    }
}
