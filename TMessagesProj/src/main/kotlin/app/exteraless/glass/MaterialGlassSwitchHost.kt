package app.exteraless.glass

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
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
import kotlin.math.abs

/**
 * Attaches a real Compose `:materialglass` [GlassSwitch] inside [InlineGlass] over a cell's legacy
 * [Switch] slot when MaterialGlass (Compose) is enabled on Android 14+.
 *
 * The legacy [Switch] stays INVISIBLE so every existing caller inspecting `checkBox.isChecked()` or
 * accessibility properties keeps working untouched.
 */
object MaterialGlassSwitchHost {

    const val TAG = "MG_COMPOSE_SWITCH"

    private class StateHolder {
        val checked: MutableState<Boolean> = mutableStateOf(false)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
    }

    private val states = WeakHashMap<View, StateHolder>()

    /**
     * Prevents `ActionBarLayout` swipe-back and `RecyclerListView` interception while pressing or
     * horizontally dragging a switch (both OFF -> ON and ON -> OFF), while still releasing clearly
     * vertical drags back to the scrolling list.
     */
    private class TouchLockFrameLayout(context: Context) : FrameLayout(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var lockedHorizontal = false
        private var releasedVertical = false

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    lockedHorizontal = false
                    releasedVertical = false
                    // Cancel ActionBarLayout's slide-back tracker immediately (it triggers at 0.15cm).
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(ev.rawX - downX)
                    val dy = abs(ev.rawY - downY)
                    if (!lockedHorizontal && !releasedVertical) {
                        if (dx > touchSlop * 0.4f && dx >= dy) {
                            lockedHorizontal = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                        } else if (dy > touchSlop && dy > dx * 1.4f) {
                            releasedVertical = true
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    } else if (lockedHorizontal) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lockedHorizontal = false
                    releasedVertical = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.dispatchTouchEvent(ev)
        }
    }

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
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT))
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
