package app.exteraless.glass

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.core.content.ContextCompat
import dev.supergooey.materialglass.components.GlassSlider
import dev.supergooey.materialglass.components.GlassSliderDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import java.util.WeakHashMap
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
        if (child.visibility != View.VISIBLE || !child.isAttachedToWindow || child.width <= 0 || child.height <= 0) {
            return false
        }
        val compose = (child as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow && compose.width > 0 && compose.height > 0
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
        if (!composeEnabled || !visible || !ensureComposeOwners(host)) {
            existing?.visibility = View.GONE
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        val safeFraction = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        if (abs(state.value.floatValue - safeFraction) > 1e-4f) {
            state.value.floatValue = safeFraction
        }
        state.steps.intValue = if (steps in 1..MAX_VISUAL_STEPS) steps else 0
        state.enabled.value = enabled
        state.onChange = if (listener != null) {
            { f, done -> listener.onChange(f, done) }
        } else {
            null
        }
        wrapper.visibility = View.VISIBLE
        wrapper.alpha = if (enabled) 1f else 0.5f
        ensureSizedToParent(host, wrapper)
        return true
    }

    @JvmStatic
    fun syncValue(host: FrameLayout, fraction: Float) {
        if (fraction.isNaN()) return
        val wrapper = findHost(host) ?: return
        val safe = fraction.coerceIn(0f, 1f)
        val state = states[wrapper] ?: return
        if (abs(state.value.floatValue - safe) > 1e-4f) {
            state.value.floatValue = safe
        }
    }

    /**
     * Creates a standalone Apple iOS 26.1-style icon-flanked slider view:
     * `[leftIcon] ---(o)--- [rightIcon]`.
     * Returns `null` when Compose MaterialGlass is disabled or below Android 14 so callers
     * can fall back cleanly to a `SeekBarView` layout.
     */
    @JvmStatic
    fun createIconSliderView(
        context: Context,
        @DrawableRes leftIconRes: Int,
        @DrawableRes rightIconRes: Int,
        initialFraction: Float,
        steps: Int,
        enabled: Boolean,
        listener: ChangeListener?,
    ): View? {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val container = TouchLockFrameLayout(context)
        if (!ensureComposeOwners(container)) {
            return null
        }
        val state = StateHolder().apply {
            value.floatValue = if (initialFraction.isNaN()) 0f else initialFraction.coerceIn(0f, 1f)
            this.steps.intValue = if (steps in 1..MAX_VISUAL_STEPS) steps else 0
            this.enabled.value = enabled
            onChange = if (listener != null) {
                { f, done -> listener.onChange(f, done) }
            } else {
                null
            }
        }
        container.apply {
            tag = TAG
            states[this] = state
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            alpha = if (enabled) 1f else 0.5f
        }
        val iconColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon)
        val iconSizePx = AndroidUtilities.dp(20f)
        val iconMarginPx = AndroidUtilities.dp(18f)
        if (leftIconRes != 0) {
            val leftIcon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                ContextCompat.getDrawable(context, leftIconRes)?.let { setImageDrawable(it.mutate()) }
                colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
            }
            val lp = FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.LEFT or Gravity.CENTER_VERTICAL).apply {
                leftMargin = iconMarginPx
            }
            container.addView(leftIcon, lp)
        }
        if (rightIconRes != 0) {
            val rightIcon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                ContextCompat.getDrawable(context, rightIconRes)?.let { setImageDrawable(it.mutate()) }
                colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
            }
            val lp = FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply {
                rightMargin = iconMarginPx
            }
            container.addView(rightIcon, lp)
        }
        val composeView = createSliderComposeView(context, state)
        val sliderLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.CENTER,
        ).apply {
            leftMargin = AndroidUtilities.dp(if (leftIconRes != 0) 48f else 16f)
            rightMargin = AndroidUtilities.dp(if (rightIconRes != 0) 48f else 16f)
        }
        container.addView(composeView, sliderLp)
        return container
    }

    @JvmStatic
    fun updateIconSliderValue(view: View, fraction: Float) {
        if (fraction.isNaN()) return
        val safe = fraction.coerceIn(0f, 1f)
        val state = states[view] ?: return
        if (abs(state.value.floatValue - safe) > 1e-4f) {
            state.value.floatValue = safe
        }
    }

    @JvmStatic
    fun updateIconSliderEnabled(view: View, enabled: Boolean) {
        states[view]?.enabled?.value = enabled
        view.alpha = if (enabled) 1f else 0.5f
    }

    @JvmStatic
    fun updateIconSliderColors(view: View, iconColor: Int) {
        val group = view as? ViewGroup ?: return
        val filter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
        for (i in 0 until group.childCount) {
            (group.getChildAt(i) as? ImageView)?.colorFilter = filter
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
                || !compose.rootView.isAttachedToWindow
                || (!ensureComposeOwners(compose) && compose.findViewTreeLifecycleOwner() == null)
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
    private fun createSliderComposeView(context: Context, state: StateHolder): ComposeView {
        return ComposeView(context).apply {
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSliderDefaults.ThumbHeight, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassSliderDefaults.ThumbAlpha)
                    }
                    val activeColor = remember(version, scheme) {
                        applyGlassTint(scheme.primary)
                    }
                    val inactiveColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val activeTick = remember(version, scheme, activeColor) {
                        currentGlassSurfaceContentColor(scheme, activeColor)
                    }
                    val inactiveTick = remember(version, scheme, inactiveColor) {
                        currentGlassSurfaceContentColor(scheme, inactiveColor)
                    }
                    val sliderColors = GlassSliderDefaults.colors(
                        activeTrackColor = activeColor,
                        inactiveTrackColor = inactiveColor,
                        activeTickColor = activeTick,
                        inactiveTickColor = inactiveTick,
                        thumbColor = activeColor.copy(alpha = tintAlpha),
                    )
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
                                colors = sliderColors,
                                thumbAppearance = appearance,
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
            tag = TAG
            states[this] = state
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
        }
        val composeView = createSliderComposeView(parent.context, state)
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        ensureSizedToParent(parent, wrapper)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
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
