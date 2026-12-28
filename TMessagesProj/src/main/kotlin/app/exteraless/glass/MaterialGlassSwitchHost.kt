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
import androidx.compose.runtime.MutableState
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
    }

    private val states = WeakHashMap<View, StateHolder>()

    @JvmStatic
    fun isActive(cell: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val host = findHost(cell) ?: return false
        if (host.visibility != View.VISIBLE || !host.isAttachedToWindow || host.width <= 0 || host.height <= 0) {
            return false
        }
        val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow && compose.width > 0 && compose.height > 0
    }

    @JvmStatic
    fun sync(cell: FrameLayout, legacySwitch: Switch?, visible: Boolean) {
        if (legacySwitch == null) {
            return
        }
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(cell)
        if (!composeEnabled || !visible || !ensureComposeOwners(cell)) {
            if (existing != null) {
                existing.visibility = View.GONE
            }
            if (visible && legacySwitch.visibility == View.INVISIBLE) {
                legacySwitch.visibility = View.VISIBLE
            }
            return
        }
        legacySwitch.visibility = View.INVISIBLE
        val host = existing ?: createHost(cell, legacySwitch)
        val state = getState(host)
        state.checked.value = legacySwitch.isChecked
        val isEnabled = cell.isEnabled && legacySwitch.isEnabled
        state.enabled.value = isEnabled
        host.alpha = if (isEnabled) 1f else 0.5f
        host.visibility = View.VISIBLE
        syncLayout(cell, host, legacySwitch)
    }

    @JvmStatic
    fun syncChecked(cell: FrameLayout, legacySwitch: Switch?, checked: Boolean) {
        if (legacySwitch == null) {
            return
        }
        val host = findHost(cell) ?: return
        getState(host).checked.value = checked
    }

    @JvmStatic
    fun syncEnabled(cell: FrameLayout, enabled: Boolean) {
        val host = findHost(cell) ?: return
        getState(host).enabled.value = enabled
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
        val wrapper = TouchLockFrameLayout(cell.context).apply {
            tag = TAG
            states[this] = state
            isClickable = true
            isFocusable = false
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(cell.context).apply {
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
                        currentGlassAppearance(GlassSwitchDefaults.TrackHeight, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassSwitchDefaults.TintAlpha)
                    }
                    val trackOff = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val trackOn = remember(version, scheme) {
                        applyGlassTint(scheme.primary)
                    }
                    val thumbOffContent = remember(version, scheme, trackOn) {
                        currentGlassSurfaceContentColor(scheme, trackOn)
                    }
                    val thumbOnContent = remember(version, scheme, trackOff) {
                        currentGlassSurfaceContentColor(scheme, trackOff)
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
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE && cell.width > 0 && cell.height > 0) {
                        syncLayout(cell, wrapper, legacySwitch)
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
                || !compose.rootView.isAttachedToWindow
                || (!ensureComposeOwners(compose) && compose.findViewTreeLifecycleOwner() == null)
            ) {
                if (!host.isLayoutRequested) {
                    host.requestLayout()
                }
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
