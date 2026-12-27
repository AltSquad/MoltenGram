package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassRadioButton
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassRadioButton] inside [InlineGlass] over a
 * `RadioCell` or `DialogRadioCell`'s legacy radio button when MaterialGlass (Compose) is enabled.
 */
object MaterialGlassRadioHost {

    const val TAG = "MG_COMPOSE_RADIO"

    private class StateHolder {
        val selected: MutableState<Boolean> = mutableStateOf(false)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
    }

    private val states = WeakHashMap<View, StateHolder>()

    @JvmStatic
    fun sync(cell: FrameLayout, legacyRadio: View?, selected: Boolean, visible: Boolean) {
        if (legacyRadio == null) {
            return
        }
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(cell)
        if (!composeEnabled || !visible || !ensureComposeOwners(cell)) {
            existing?.visibility = View.GONE
            if (visible && legacyRadio.visibility == View.INVISIBLE) {
                legacyRadio.visibility = View.VISIBLE
            }
            return
        }
        legacyRadio.visibility = View.INVISIBLE
        val host = existing ?: createHost(cell, legacyRadio)
        val state = states.getOrPut(host) { StateHolder() }
        state.selected.value = selected
        val isEnabled = cell.isEnabled && legacyRadio.isEnabled
        state.enabled.value = isEnabled
        host.alpha = if (isEnabled) 1f else 0.5f
        host.visibility = View.VISIBLE
        syncLayout(host, legacyRadio)
    }

    @JvmStatic
    fun syncSelected(cell: FrameLayout, selected: Boolean) {
        val host = findHost(cell) ?: return
        states[host]?.selected?.value = selected
    }

    @JvmStatic
    fun syncEnabled(cell: FrameLayout, enabled: Boolean) {
        val host = findHost(cell) ?: return
        states[host]?.enabled?.value = enabled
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

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(cell: FrameLayout, legacyRadio: View): View {
        val state = StateHolder()
        return ComposeView(cell.context).apply {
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
                        currentGlassAppearance(24.dp, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha().coerceAtLeast(0.62f)
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassRadioButton(
                                selected = state.selected.value,
                                onClick = null,
                                enabled = state.enabled.value,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
                        }
                    }
                }
            }
            cell.clipChildren = false
            cell.addView(this, createParams(legacyRadio))
            // RadioCell and DialogRadioCell skip super.onMeasure, so keep the Compose radio
            // explicitly measured and centered over legacyRadio.
            legacyRadio.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (this.visibility == View.VISIBLE) {
                    layoutHostFromLegacy(this, legacyRadio)
                }
            }
            val compose = this
            compose.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.post {
                        if (compose.isAttachedToWindow && compose.visibility == View.VISIBLE) {
                            layoutHostFromLegacy(compose, legacyRadio)
                        }
                    }
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            })
        }
    }

    private fun createParams(legacyRadio: View): FrameLayout.LayoutParams {
        val lp = legacyRadio.layoutParams as? FrameLayout.LayoutParams
        val sizePx = AndroidUtilities.dp(32f)
        val gravity = lp?.gravity ?: ((if (LocaleController.isRTL) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL)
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

    private fun syncLayout(host: View, legacyRadio: View) {
        val lp = legacyRadio.layoutParams as? FrameLayout.LayoutParams
        val hlp = host.layoutParams as? FrameLayout.LayoutParams
        if (lp != null && hlp != null) {
            val desired = createParams(legacyRadio)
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
        layoutHostFromLegacy(host, legacyRadio)
    }

    private fun layoutHostFromLegacy(host: View, legacyRadio: View) {
        if (legacyRadio.width <= 0 || legacyRadio.height <= 0) {
            return
        }
        if (!host.isAttachedToWindow
            || host.windowToken == null
            || !host.rootView.isAttachedToWindow
            || (!ensureComposeOwners(host) && host.findViewTreeLifecycleOwner() == null)
        ) {
            if (!host.isLayoutRequested) {
                host.requestLayout()
            }
            return
        }
        val sizePx = AndroidUtilities.dp(32f)
        val cx = (legacyRadio.left + legacyRadio.right) / 2
        val cy = (legacyRadio.top + legacyRadio.bottom) / 2
        val l = cx - sizePx / 2
        val t = cy - sizePx / 2
        if (host.measuredWidth != sizePx
            || host.measuredHeight != sizePx
            || host.left != l
            || host.top != t
            || host.right != l + sizePx
            || host.bottom != t + sizePx
        ) {
            host.measure(
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
            )
            host.layout(l, t, l + sizePx, t + sizePx)
        }
    }
}
