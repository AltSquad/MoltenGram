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
import androidx.core.content.ContextCompat
import dev.supergooey.materialglass.components.GlassSlider
import dev.supergooey.materialglass.components.GlassSliderDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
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
        if (abs(state.value.floatValue - safe) > 1e-4f) {
            state.value.floatValue = safe
        }
    }

    /**
     * Creates a standalone Apple iOS 26.1-style icon-flanked slider view:
     * `[leftIcon] ---(o)--- [rightIcon]`.
     * Returns `null` when Compose MaterialGlass is disabled or below Android 14 so callers
     * can fall back cleanly to a `SeekBarView` layout. The [ComposeView] is created lazily when
     * the container is actually attached to a window with Compose owners.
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
            this.listener = listener
            wanted = true
        }
        container.apply {
            tag = HostTag(state)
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
        val sliderLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.CENTER,
        ).apply {
            leftMargin = AndroidUtilities.dp(if (leftIconRes != 0) 48f else 16f)
            rightMargin = AndroidUtilities.dp(if (rightIconRes != 0) 48f else 16f)
        }
        var composeAdded = false
        var pendingRetry: Runnable? = null
        fun addComposeNow() {
            if (composeAdded || !container.isAttachedToWindow) return
            composeAdded = true
            container.addView(createSliderComposeView(context, state), sliderLp)
        }
        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                state.hostDetached = false
                if (composeAdded) {
                    ensureComposeOwners(container)
                    return
                }
                if (ensureComposeOwners(container)) {
                    addComposeNow()
                } else {
                    pendingRetry?.let { container.removeCallbacks(it) }
                    val r = Runnable {
                        pendingRetry = null
                        if (container.isAttachedToWindow && !composeAdded && ensureComposeOwners(container)) {
                            addComposeNow()
                        }
                    }
                    pendingRetry = r
                    container.postDelayed(r, 32L)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                state.hostDetached = true
                pendingRetry?.let { container.removeCallbacks(it) }
                pendingRetry = null
            }
        })
        return container
    }

    @JvmStatic
    fun updateIconSliderValue(view: View, fraction: Float) {
        if (fraction.isNaN()) return
        val safe = fraction.coerceIn(0f, 1f)
        val state = stateOf(view) ?: return
        if (abs(state.value.floatValue - safe) > 1e-4f) {
            state.value.floatValue = safe
        }
    }

    @JvmStatic
    fun updateIconSliderEnabled(view: View, enabled: Boolean) {
        val state = stateOf(view)
        if (state != null) {
            state.enabled.value = enabled
        }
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
            createSliderComposeView(parent.context, state),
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
                || !compose.rootView.isAttachedToWindow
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
    private fun createSliderComposeView(context: Context, state: StateHolder): ComposeView {
        return ComposeView(context).apply {
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                DisposableEffect(Unit) {
                    state.composed = true
                    onDispose {
                        state.composed = false
                    }
                }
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
                                    state.listener?.onChange(v, false)
                                },
                                onValueChangeFinished = {
                                    state.listener?.onChange(state.value.floatValue, true)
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
                val r = Runnable {
                    pendingSize = null
                    if (!state.wanted || !wrapper.isAttachedToWindow || wrapper.visibility != View.VISIBLE) {
                        return@Runnable
                    }
                    ensureSizedToParent(parent, wrapper)
                }
                pendingSize = r
                wrapper.post(r)
            }

            override fun onViewDetachedFromWindow(v: View) {
                cancelPending()
                state.hostDetached = true
                state.composed = false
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
