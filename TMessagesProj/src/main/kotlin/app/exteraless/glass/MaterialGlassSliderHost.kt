package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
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
import kotlin.math.abs

/**
 * Attaches a real Compose `:materialglass` [GlassSlider] inside [InlineGlass] to `SeekBarView`
 * (which powers `SlideIntChooseView`, `LiquidGlassSettingsActivity`, and in-app sliders) when
 * MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSliderHost {

    const val TAG = "MG_COMPOSE_SLIDER"
    private const val MAX_VISUAL_STEPS = 18

    private class StateHolder {
        val value: MutableFloatState = mutableFloatStateOf(0f)
        val steps: MutableIntState = mutableIntStateOf(0)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
        var listener: ChangeListener? = null
        var wanted: Boolean = false
        var composed: Boolean = false
        var hostDetached: Boolean = false
        var isDragging: Boolean = false
    }

    /** Stored in the host/container tag; avoids WeakHashMap values pinning legacy parent views. */
    private class HostTag(val state: StateHolder)

    private fun stateOf(view: View): StateHolder? = (view.tag as? HostTag)?.state

    fun interface ChangeListener {
        fun onChange(fraction: Float, finished: Boolean)
    }

    private fun isRendered(host: View): Boolean {
        if (host.visibility != View.VISIBLE || !host.isAttachedToWindow) return false
        if (host.width <= 0 || host.height <= 0) return false
        val state = stateOf(host) ?: return false
        if (!state.wanted || !state.composed) return false
        val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.visibility == View.VISIBLE &&
            compose.isAttachedToWindow &&
            compose.width > 0 &&
            compose.height > 0
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(host) ?: return false
        return isRendered(child)
    }

    @JvmStatic
    fun shouldSuppressCanvas(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val wrapper = findHost(host) ?: return false
        val state = stateOf(wrapper) ?: return false
        return state.wanted && !state.hostDetached && wrapper.visibility == View.VISIBLE && ensureComposeOwners(host)
    }

    @JvmStatic
    fun isDragging(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(host) ?: return false
        return stateOf(child)?.isDragging == true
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
            existing?.let { wrapper ->
                stateOf(wrapper)?.let { state ->
                    state.wanted = false
                    state.isDragging = false
                    state.listener = null
                }
                wrapper.visibility = View.GONE
            }
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = stateOf(wrapper) ?: return false
        state.wanted = true
        val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        if (abs(state.value.floatValue - safeFraction) > 1e-4f) {
            state.value.floatValue = safeFraction
        }
        val safeSteps = if (steps in 1..MAX_VISUAL_STEPS) steps else 0
        if (state.steps.intValue != safeSteps) {
            state.steps.intValue = safeSteps
        }
        if (state.enabled.value != enabled) {
            state.enabled.value = enabled
        }
        state.listener = listener
        if (!host.isAttachedToWindow || host.windowToken == null || state.hostDetached) {
            wrapper.visibility = View.GONE
            return false
        }
        if (!ensureComposeOwners(host)) {
            wrapper.visibility = View.GONE
            return false
        }
        attachComposeIfNeeded(host, wrapper, state)
        wrapper.visibility = View.VISIBLE
        wrapper.alpha = if (enabled) 1f else 0.5f
        ensureSizedToParent(host, wrapper)
        return isRendered(wrapper)
    }

    @JvmStatic
    fun syncValue(host: FrameLayout, fraction: Float) {
        if (fraction.isNaN()) return
        val wrapper = findHost(host) ?: return
        val safe = fraction.coerceIn(0f, 1f)
        val state = stateOf(wrapper) ?: return
        if (state.isDragging) return
        if (abs(state.value.floatValue - safe) > 1e-4f) {
            state.value.floatValue = safe
        }
    }

    private fun findHost(parent: FrameLayout): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.tag is HostTag) {
                return child
            }
        }
        return null
    }

    private fun attachComposeIfNeeded(parent: FrameLayout, wrapper: View, state: StateHolder) {
        if (wrapper !is ViewGroup || wrapper.childCount > 0) return
        if (!wrapper.isAttachedToWindow || !ensureComposeOwners(wrapper)) return
        wrapper.addView(
            createSliderComposeView(parent, state),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
    }

    private fun ensureSizedToParent(parent: ViewGroup, wrapper: View) {
        val pl = parent.paddingLeft
        val pt = parent.paddingTop
        val pw = (parent.width - pl - parent.paddingRight).coerceAtLeast(0)
        val ph = (parent.height - pt - parent.paddingBottom).coerceAtLeast(0)
        if (pw <= 0 || ph <= 0) {
            return
        }
        if (wrapper.width != pw
            || wrapper.height != ph
            || wrapper.left != pl
            || wrapper.top != pt
            || wrapper.measuredWidth != pw
            || wrapper.measuredHeight != ph
            || wrapper.isLayoutRequested
        ) {
            val compose = (wrapper as? ViewGroup)?.getChildAt(0) as? ComposeView
            if (compose == null
                || !wrapper.isAttachedToWindow
                || !compose.isAttachedToWindow
                || compose.windowToken == null
                || compose.rootView?.isAttachedToWindow != true
                || !ensureComposeOwners(compose)
            ) {
                if (!wrapper.isLayoutRequested) {
                    wrapper.requestLayout()
                }
                return
            }
            wrapper.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
            )
            wrapper.layout(pl, pt, pl + pw, pt + ph)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createSliderComposeView(parent: FrameLayout, state: StateHolder): ComposeView {
        return ComposeView(parent.context).apply {
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                DisposableEffect(Unit) {
                    state.composed = true
                    parent.invalidate()
                    onDispose {
                        state.composed = false
                        state.isDragging = false
                        parent.invalidate()
                    }
                }
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val scheme = MaterialTheme.colorScheme
                    val activeColor = remember(version, scheme) {
                        applyGlassTint(scheme.primary).copy(alpha = 1f)
                    }
                    val inactiveColor = remember(version, scheme) {
                        applyGlassTint(scheme.primaryContainer).copy(alpha = 1f)
                    }
                    val sliderColors = GlassSliderDefaults.colors(
                        activeTrackColor = activeColor,
                        inactiveTrackColor = inactiveColor,
                        activeTickColor = scheme.onPrimary,
                        inactiveTickColor = scheme.onPrimaryContainer,
                        thumbColor = activeColor,
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassSlider(
                                value = state.value.floatValue,
                                onValueChange = { v ->
                                    state.isDragging = true
                                    state.value.floatValue = v
                                    state.listener?.onChange(v, false)
                                },
                                onValueChangeFinished = {
                                    state.isDragging = false
                                    state.listener?.onChange(state.value.floatValue, true)
                                },
                                enabled = state.enabled.value,
                                steps = state.steps.intValue,
                                colors = sliderColors,
                                thumbAppearance = GlassSliderDefaults.ThumbAppearance,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(parent: FrameLayout): View {
        val state = StateHolder()
        val wrapper = TouchLockFrameLayout(parent.context).apply {
            tag = HostTag(state)
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
        }
        var pendingSize: Runnable? = null
        fun cancelPending() {
            pendingSize?.let { wrapper.removeCallbacks(it) }
            pendingSize = null
        }
        wrapper.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                state.hostDetached = false
                if (!state.wanted) {
                    wrapper.visibility = View.GONE
                    return
                }
                if (!ensureComposeOwners(parent)) {
                    wrapper.visibility = View.GONE
                    return
                }
                attachComposeIfNeeded(parent, wrapper, state)
                wrapper.visibility = View.VISIBLE
                cancelPending()
                if (parent.width > 0 && parent.height > 0) {
                    ensureSizedToParent(parent, wrapper)
                    parent.invalidate()
                } else {
                    val r = Runnable {
                        pendingSize = null
                        if (!state.wanted || !wrapper.isAttachedToWindow || wrapper.visibility != View.VISIBLE) {
                            return@Runnable
                        }
                        ensureSizedToParent(parent, wrapper)
                        parent.invalidate()
                    }
                    pendingSize = r
                    wrapper.post(r)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                cancelPending()
                state.hostDetached = true
                state.composed = false
                state.isDragging = false
                wrapper.visibility = View.GONE
                state.listener = null
            }
        })
        parent.clipChildren = false
        parent.addView(
            wrapper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return wrapper
    }
}
