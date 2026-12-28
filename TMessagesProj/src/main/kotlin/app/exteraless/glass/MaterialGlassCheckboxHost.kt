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
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassCheckbox
import dev.supergooey.materialglass.components.GlassCheckboxDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.ui.ActionBar.Theme
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassCheckbox] inside [InlineGlass] over a
 * `CheckBoxCell`'s legacy checkbox view when MaterialGlass (Compose) is enabled on Android 14+.
 * Clicks pass through to the cell so existing `onItemClick` / section click logic keeps working.
 */
object MaterialGlassCheckboxHost {

    const val TAG = "MG_COMPOSE_CHECKBOX"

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
    fun sync(cell: FrameLayout, legacyCheck: View?, checked: Boolean, visible: Boolean) {
        if (legacyCheck == null) {
            return
        }
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(cell)
        if (!composeEnabled || !visible || !ensureComposeOwners(cell)) {
            existing?.visibility = View.GONE
            if (visible && legacyCheck.visibility == View.INVISIBLE) {
                legacyCheck.visibility = View.VISIBLE
            }
            return
        }
        legacyCheck.visibility = View.INVISIBLE
        val host = existing ?: createHost(cell, legacyCheck)
        val state = states.getOrPut(host) { StateHolder() }
        state.checked.value = checked
        val isEnabled = cell.isEnabled && legacyCheck.isEnabled
        state.enabled.value = isEnabled
        host.alpha = if (isEnabled) 1f else 0.5f
        host.visibility = View.VISIBLE
        host.translationX = legacyCheck.translationX
        syncLayout(host, legacyCheck)
    }

    @JvmStatic
    fun syncChecked(cell: FrameLayout, checked: Boolean) {
        val host = findHost(cell) ?: return
        states[host]?.checked?.value = checked
    }

    @JvmStatic
    fun syncEnabled(cell: FrameLayout, enabled: Boolean) {
        val host = findHost(cell) ?: return
        states[host]?.enabled?.value = enabled
        host.alpha = if (enabled) 1f else 0.5f
    }

    @JvmStatic
    fun syncTranslationX(cell: FrameLayout, translationX: Float) {
        findHost(cell)?.translationX = translationX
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

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(cell: FrameLayout, legacyCheck: View): View {
        val state = StateHolder()
        val wrapper = GlassGuardFrameLayout(cell.context).apply {
            tag = TAG
            states[this] = state
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(cell.context).apply {
            isClickable = false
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
                        currentGlassAppearance(24.dp, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassCheckboxDefaults.TintAlpha)
                    }
                    val containerColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val checkedColor = remember(version, scheme) {
                        applyGlassTint(scheme.primary)
                    }
                    val outlineColor = remember(version, scheme, containerColor) {
                        currentGlassSurfaceContentColor(scheme, containerColor)
                    }
                    val markColor = remember(version, scheme, checkedColor) {
                        currentGlassSurfaceContentColor(scheme, checkedColor)
                    }
                    val checkboxColors = GlassCheckboxDefaults.colors(
                        containerColor = containerColor,
                        checkedContainerColor = checkedColor,
                        outlineColor = outlineColor,
                        markColor = markColor,
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassCheckbox(
                                checked = state.checked.value,
                                onCheckedChange = null,
                                enabled = state.enabled.value,
                                colors = checkboxColors,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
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
        cell.clipChildren = false
        cell.addView(wrapper, createParams(legacyCheck))
        // CheckBoxCell.onMeasure skips super.onMeasure in standard modes, so keep the
        // Compose checkbox explicitly measured and centered over legacyCheck.
        legacyCheck.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (wrapper.visibility == View.VISIBLE) {
                layoutHostFromLegacy(wrapper, legacyCheck)
            }
        }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        layoutHostFromLegacy(wrapper, legacyCheck)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        return wrapper
    }

    private fun createParams(legacyCheck: View): FrameLayout.LayoutParams {
        val lp = legacyCheck.layoutParams as? FrameLayout.LayoutParams
        val sizePx = AndroidUtilities.dp(32f)
        val gravity = lp?.gravity ?: ((if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL)
        val p = FrameLayout.LayoutParams(sizePx, sizePx, gravity)
        if (lp != null) {
            val legacyW = if (lp.width > 0) lp.width else AndroidUtilities.dp(22f)
            val legacyH = if (lp.height > 0) lp.height else AndroidUtilities.dp(22f)
            val extraH = ((sizePx - legacyW) / 2).coerceAtLeast(0)
            val extraV = ((sizePx - legacyH) / 2).coerceAtLeast(0)
            p.leftMargin = (lp.leftMargin - extraH).coerceAtLeast(0)
            p.rightMargin = (lp.rightMargin - extraH).coerceAtLeast(0)
            p.topMargin = (lp.topMargin - extraV).coerceAtLeast(0)
            p.bottomMargin = (lp.bottomMargin - extraV).coerceAtLeast(0)
        }
        return p
    }

    private fun syncLayout(host: View, legacyCheck: View) {
        val lp = legacyCheck.layoutParams as? FrameLayout.LayoutParams
        val hlp = host.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && hlp != null) {
            val desired = createParams(legacyCheck)
            if (hlp.gravity != desired.gravity
                || hlp.leftMargin != desired.leftMargin
                || hlp.rightMargin != desired.rightMargin
                || hlp.topMargin != desired.topMargin
                || hlp.bottomMargin != desired.bottomMargin
            ) {
                hlp.gravity = desired.gravity
                hlp.leftMargin = desired.leftMargin
                hlp.rightMargin = desired.rightMargin
                hlp.topMargin = desired.topMargin
                hlp.bottomMargin = desired.bottomMargin
                host.layoutParams = hlp
            }
        }
        layoutHostFromLegacy(host, legacyCheck)
    }

    private fun layoutHostFromLegacy(host: View, legacyCheck: View) {
        if (legacyCheck.width <= 0 || legacyCheck.height <= 0) {
            return
        }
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
        val sizePx = AndroidUtilities.dp(32f)
        val cx = (legacyCheck.left + legacyCheck.right) / 2
        val cy = (legacyCheck.top + legacyCheck.bottom) / 2
        val l = cx - sizePx / 2
        val t = cy - sizePx / 2
        if (host.measuredWidth != sizePx
            || host.measuredHeight != sizePx
            || host.left != l
            || host.top != t
            || host.right != l + sizePx
            || host.bottom != t + sizePx
            || host.isLayoutRequested
        ) {
            host.measure(
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
            )
            host.layout(l, t, l + sizePx, t + sizePx)
        }
    }
}
