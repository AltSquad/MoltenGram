package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.findViewTreeLifecycleOwner
import dev.supergooey.materialglass.components.GlassSwitch
import dev.supergooey.materialglass.components.GlassSwitchDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.Switch
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassSwitch] inside [InlineGlass] over a cell's legacy
 * [Switch] slot when MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSwitchHost {

    const val TAG = "MG_COMPOSE_SWITCH"

    private class StateHolder {
        val checked: MutableState<Boolean> = mutableStateOf(false)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
        @Volatile var composedOnce: Boolean = false
        @Volatile var wantVisible: Boolean = false
        @Volatile var compositionToken: Any? = null
        @Volatile var legacyRef: WeakReference<View>? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    private fun isComposeAllowed(): Boolean =
        LiquidGlassConfig.isMaterialGlassComposeEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    private fun isHostCompositionReady(host: View): Boolean {
        if (!isComposeAllowed()) {
            return false
        }
        val state = states[host] ?: return false
        if (!state.composedOnce) {
            return false
        }
        if (!host.isAttachedToWindow || host.windowToken == null) {
            return false
        }
        if (host.width <= 0 || host.height <= 0) {
            return false
        }
        val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        if (compose.parent !== host) {
            return false
        }
        if (!compose.isAttachedToWindow || compose.windowToken == null) {
            return false
        }
        if (compose.rootView?.isAttachedToWindow != true) {
            return false
        }
        if (compose.width <= 0 || compose.height <= 0) {
            return false
        }
        return true
    }

    private fun isHostRendered(host: View): Boolean =
        host.visibility == View.VISIBLE && isHostCompositionReady(host)

    private fun restoreLegacy(legacy: View?) {
        if (legacy != null && legacy.visibility == View.INVISIBLE) {
            legacy.visibility = View.VISIBLE
        }
    }

    private fun refreshHost(host: View) {
        val state = states[host] ?: return
        val legacy = state.legacyRef?.get()
        if (!state.wantVisible || !isComposeAllowed()) {
            if (host.visibility != View.GONE) {
                host.visibility = View.GONE
            }
            restoreLegacy(legacy)
            return
        }
        if (isHostCompositionReady(host)) {
            if (host.visibility != View.VISIBLE) {
                host.visibility = View.VISIBLE
            }
            if (legacy != null && legacy.visibility == View.VISIBLE) {
                legacy.visibility = View.INVISIBLE
            }
        } else {
            if (host.visibility != View.INVISIBLE) {
                host.visibility = View.INVISIBLE
            }
            restoreLegacy(legacy)
        }
    }

    @JvmStatic
    fun isActive(cell: FrameLayout): Boolean {
        if (!isComposeAllowed()) {
            return false
        }
        val host = findHost(cell) ?: return false
        return isHostRendered(host)
    }

    @JvmStatic
    fun sync(cell: FrameLayout, legacySwitch: Switch?, visible: Boolean) {
        if (legacySwitch == null) {
            return
        }
        val composeEnabled = isComposeAllowed()
        val existing = findHost(cell)
        if (!composeEnabled || !visible || !ensureComposeOwners(cell)) {
            if (existing != null) {
                val state = states[existing]
                state?.wantVisible = false
                state?.legacyRef = WeakReference<View>(legacySwitch)
                if (existing.visibility != View.GONE) {
                    existing.visibility = View.GONE
                }
            }
            restoreLegacy(legacySwitch)
            return
        }
        val host = existing ?: createHost(cell, legacySwitch)
        val state = getState(host)
        state.wantVisible = true
        state.legacyRef = WeakReference<View>(legacySwitch)
        state.checked.value = legacySwitch.isChecked
        val isEnabled = cell.isEnabled && legacySwitch.isEnabled
        state.enabled.value = isEnabled
        host.alpha = if (isEnabled) 1f else 0.5f
        if (host.visibility == View.GONE) {
            // Pending composition/layout; stays INVISIBLE until the Compose child is actually sized
            // and composed so the legacy control remains visible during fallback.
            host.visibility = View.INVISIBLE
        }
        syncLayout(cell, host, legacySwitch)
        refreshHost(host)
    }

    @JvmStatic
    fun syncChecked(cell: FrameLayout, legacySwitch: Switch?, checked: Boolean) {
        if (legacySwitch == null) {
            return
        }
        val host = findHost(cell) ?: return
        states[host]?.checked?.value = checked
    }

    @JvmStatic
    fun syncEnabled(cell: FrameLayout, enabled: Boolean) {
        val host = findHost(cell) ?: return
        val state = states[host] ?: return
        state.enabled.value = enabled
        host.alpha = if (enabled) 1f else 0.5f
    }

    private fun findHost(cell: FrameLayout): View? {
        for (i in 0 until cell.childCount) {
            val child = cell.getChildAt(i)
            if (TAG == child.tag) {
                return child
            }
        }
        return null
    }

    private fun getState(host: View): StateHolder =
        states.getOrPut(host) { StateHolder() }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(cell: FrameLayout, legacySwitch: Switch): View {
        val state = StateHolder()
        state.wantVisible = true
        state.legacyRef = WeakReference<View>(legacySwitch)
        val wrapper = TouchLockFrameLayout(cell.context).apply {
            tag = TAG
            states[this] = state
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            visibility = View.INVISIBLE
        }
        val composeView = ComposeView(cell.context).apply {
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                val compositionToken = remember { Any() }
                DisposableEffect(compositionToken) {
                    onDispose {
                        if (state.compositionToken === compositionToken) {
                            state.compositionToken = null
                            state.composedOnce = false
                            refreshHost(wrapper)
                        }
                    }
                }
                SideEffect {
                    state.compositionToken = compositionToken
                    state.composedOnce = true
                    refreshHost(wrapper)
                }
                MoltenMaterialGlassTheme(version = version) {
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSwitchDefaults.TrackHeight, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassSwitchDefaults.TintAlpha)
                    }
                    val trackOff = remember(version, scheme) {
                        applyGlassTint(scheme.primaryContainer).copy(alpha = 1f)
                    }
                    val trackOn = remember(version, scheme) {
                        applyGlassTint(scheme.primary).copy(alpha = 1f)
                    }
                    val thumbOffContent = remember(version, scheme, trackOn) {
                        if (SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                            currentGlassSurfaceContentColor(scheme, trackOn)
                        } else {
                            scheme.onPrimary
                        }
                    }
                    val thumbOnContent = remember(version, scheme, trackOff) {
                        if (SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                            currentGlassSurfaceContentColor(scheme, trackOff)
                        } else {
                            scheme.onPrimaryContainer
                        }
                    }
                    val switchColors = GlassSwitchDefaults.colors(
                        trackColor = trackOff,
                        checkedTrackColor = trackOn,
                        thumbColor = trackOn,
                        checkedThumbColor = trackOff,
                        thumbContentColor = thumbOffContent,
                        checkedThumbContentColor = thumbOnContent,
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassSwitch(
                                checked = state.checked.value,
                                onCheckedChange = { _ ->
                                    triggerCellToggle(cell)
                                },
                                enabled = state.enabled.value,
                                colors = switchColors,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wrapper.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                state.composedOnce = false
                if (state.wantVisible && isComposeAllowed()) {
                    if (v.visibility != View.VISIBLE) {
                        v.visibility = View.INVISIBLE
                    }
                    v.requestLayout()
                    v.post {
                        val legacy = state.legacyRef?.get() as? Switch
                        if (v.isAttachedToWindow && state.wantVisible && legacy != null
                            && cell.width > 0 && cell.height > 0
                        ) {
                            syncLayout(cell, v, legacy)
                        }
                        refreshHost(v)
                    }
                }
                refreshHost(v)
            }

            override fun onViewDetachedFromWindow(v: View) {
                state.composedOnce = false
                restoreLegacy(state.legacyRef?.get())
                if (v.visibility == View.VISIBLE) {
                    v.visibility = View.INVISIBLE
                }
                refreshHost(v)
            }
        })
        wrapper.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            refreshHost(wrapper)
        }
        composeView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            refreshHost(wrapper)
        }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && state.wantVisible && wrapper.visibility != View.GONE) {
                        val legacy = state.legacyRef?.get() as? Switch
                        if (legacy != null && cell.width > 0 && cell.height > 0) {
                            syncLayout(cell, wrapper, legacy)
                        }
                        refreshHost(wrapper)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        cell.clipChildren = false
        cell.addView(wrapper, createParams(legacySwitch))
        return wrapper
    }

    private fun createParams(legacySwitch: Switch): FrameLayout.LayoutParams {
        val lp = legacySwitch.layoutParams as? FrameLayout.LayoutParams
        val widthDp = 56
        val heightDp = 40
        val widthPx = AndroidUtilities.dp(widthDp.toFloat())
        val heightPx = AndroidUtilities.dp(heightDp.toFloat())
        val gravity = lp?.gravity ?: ((if (LocaleController.isRTL) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL)
        val p = LayoutHelper.createFrame(widthDp, heightDp, gravity)
        if (lp != null) {
            val legacyW = if (lp.width > 0) lp.width else AndroidUtilities.dp(37f)
            val legacyH = if (lp.height > 0) lp.height else AndroidUtilities.dp(32f)
            val extraH = ((widthPx - legacyW) / 2).coerceAtLeast(0)
            val extraV = ((heightPx - legacyH) / 2).coerceAtLeast(0)
            p.leftMargin = (lp.leftMargin - extraH).coerceAtLeast(0)
            p.rightMargin = (lp.rightMargin - extraH).coerceAtLeast(0)
            p.topMargin = (lp.topMargin - extraV).coerceAtLeast(0)
            p.bottomMargin = (lp.bottomMargin - extraV).coerceAtLeast(0)
        }
        return p
    }

    private fun syncLayout(cell: FrameLayout, host: View, legacySwitch: Switch) {
        val lp = legacySwitch.layoutParams as? FrameLayout.LayoutParams
        val hlp = host.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && hlp != null) {
            val desired = createParams(legacySwitch)
            if (hlp.gravity != desired.gravity
                || hlp.width != desired.width
                || hlp.height != desired.height
                || hlp.leftMargin != desired.leftMargin
                || hlp.rightMargin != desired.rightMargin
                || hlp.topMargin != desired.topMargin
                || hlp.bottomMargin != desired.bottomMargin
            ) {
                hlp.gravity = desired.gravity
                hlp.width = desired.width
                hlp.height = desired.height
                hlp.leftMargin = desired.leftMargin
                hlp.rightMargin = desired.rightMargin
                hlp.topMargin = desired.topMargin
                hlp.bottomMargin = desired.bottomMargin
                host.layoutParams = hlp
            }
        }
        if (cell.width > 0 && cell.height > 0 && hlp != null
            && (host.width != hlp.width || host.height != hlp.height || host.isLayoutRequested)
        ) {
            val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView
            if (compose == null
                || !host.isAttachedToWindow
                || !compose.isAttachedToWindow
                || compose.windowToken == null
                || compose.rootView?.isAttachedToWindow != true
                || (!ensureComposeOwners(compose) && compose.findViewTreeLifecycleOwner() == null)
            ) {
                if (!host.isLayoutRequested) {
                    host.requestLayout()
                }
                refreshHost(host)
                return
            }
            host.measure(
                View.MeasureSpec.makeMeasureSpec(hlp.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(hlp.height, View.MeasureSpec.EXACTLY),
            )
            val absGravity = Gravity.getAbsoluteGravity(hlp.gravity, cell.layoutDirection)
            val left = when (absGravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
                Gravity.CENTER_HORIZONTAL -> (cell.width - hlp.width) / 2 + hlp.leftMargin - hlp.rightMargin
                Gravity.RIGHT -> cell.width - hlp.rightMargin - hlp.width
                else -> hlp.leftMargin
            }
            val top = when (absGravity and Gravity.VERTICAL_GRAVITY_MASK) {
                Gravity.CENTER_VERTICAL -> (cell.height - hlp.height) / 2 + hlp.topMargin - hlp.bottomMargin
                Gravity.BOTTOM -> cell.height - hlp.bottomMargin - hlp.height
                else -> hlp.topMargin
            }
            host.layout(left, top, left + hlp.width, top + hlp.height)
        }
        refreshHost(host)
    }

    private fun triggerCellToggle(cell: FrameLayout) {
        var parent: ViewGroup? = cell.parent as? ViewGroup
        while (parent != null) {
            if (parent is RecyclerListView) {
                parent.performItemClickFromChild(cell)
                return
            }
            parent = parent.parent as? ViewGroup
        }
        cell.performClick()
    }
}
