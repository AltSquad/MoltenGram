package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import dev.supergooey.materialglass.components.GlassSlider
import dev.supergooey.materialglass.components.GlassSliderDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassSlider] inside [InlineGlass] to `SeekBarView`
 * (which powers `SlideIntChooseView`, `LiquidGlassSettingsActivity`, and in-app sliders) when
 * MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSliderHost {

    const val TAG = "MG_COMPOSE_SLIDER"

    private class StateHolder {
        val value: MutableFloatState = mutableFloatStateOf(0f)
        val steps: MutableIntState = mutableIntStateOf(0)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
        var onChange: ((Float, Boolean) -> Unit)? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface ChangeListener {
        fun onChange(fraction: Float, finished: Boolean)
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(host) ?: return false
        return child.visibility == View.VISIBLE
    }

    @JvmStatic
    fun sync(
        host: FrameLayout,
        fraction: Float,
        steps: Int,
        enabled: Boolean,
        visible: Boolean,
        listener: ChangeListener?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(host)
        if (!composeEnabled || !visible) {
            existing?.visibility = View.GONE
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        state.value.floatValue = safeFraction
        state.steps.intValue = steps.coerceAtLeast(0)
        state.enabled.value = enabled
        state.onChange = if (listener != null) {
            { f, done -> listener.onChange(f, done) }
        } else {
            null
        }
        wrapper.visibility = View.VISIBLE
        wrapper.alpha = if (enabled) 1f else 0.5f
        return true
    }

    @JvmStatic
    fun syncValue(host: FrameLayout, fraction: Float) {
        if (fraction.isNaN()) return
        val wrapper = findHost(host) ?: return
        states[wrapper]?.value?.floatValue = fraction.coerceIn(0f, 1f)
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
    private fun createHost(parent: FrameLayout): View {
        val state = StateHolder()
        val wrapper = TouchLockFrameLayout(parent.context).apply {
            tag = TAG
            states[this] = state
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(parent.context).apply {
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSliderDefaults.ThumbHeight, isSwitch = true)
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassSlider(
                                value = state.value.floatValue,
                                onValueChange = { v ->
                                    state.value.floatValue = v
                                    state.onChange?.invoke(v, false)
                                },
                                onValueChangeFinished = {
                                    state.onChange?.invoke(state.value.floatValue, true)
                                },
                                enabled = state.enabled.value,
                                steps = state.steps.intValue,
                                thumbAppearance = appearance,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        parent.clipChildren = false
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}
