package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import dev.supergooey.materialglass.components.GlassSwitch
import dev.supergooey.materialglass.components.GlassSwitchDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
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
    fun sync(cell: FrameLayout, legacySwitch: Switch?, visible: Boolean) {
        if (legacySwitch == null) {
            return
        }
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(cell)
        if (!composeEnabled || !visible) {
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
        state.enabled.value = cell.isEnabled && legacySwitch.isEnabled
        host.visibility = View.VISIBLE
        syncLayout(host, legacySwitch)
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
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSwitchDefaults.TrackHeight, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassSwitch(
                                checked = state.checked.value,
                                onCheckedChange = { _ ->
                                    triggerCellToggle(cell)
                                },
                                enabled = state.enabled.value,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        cell.clipChildren = false
        cell.addView(wrapper, createParams(legacySwitch))
        return wrapper
    }

    private fun createParams(legacySwitch: Switch): FrameLayout.LayoutParams {
        val lp = legacySwitch.layoutParams as? FrameLayout.LayoutParams
        val widthDp = 56
        val heightDp = 40
        val gravity = lp?.gravity ?: ((if (LocaleController.isRTL) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL)
        val p = LayoutHelper.createFrame(widthDp, heightDp, gravity)
        if (lp != null) {
            val extraH = ((AndroidUtilities.dp(widthDp.toFloat()) - lp.width) / 2).coerceAtLeast(0)
            p.leftMargin = (lp.leftMargin - extraH).coerceAtLeast(0)
            p.rightMargin = (lp.rightMargin - extraH).coerceAtLeast(0)
            p.topMargin = lp.topMargin
            p.bottomMargin = lp.bottomMargin
        }
        return p
    }

    private fun syncLayout(host: View, legacySwitch: Switch) {
        val lp = legacySwitch.layoutParams as? FrameLayout.LayoutParams ?: return
        val hlp = host.layoutParams as? FrameLayout.LayoutParams ?: return
        if (hlp.gravity != lp.gravity) {
            hlp.gravity = lp.gravity
            host.layoutParams = hlp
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
