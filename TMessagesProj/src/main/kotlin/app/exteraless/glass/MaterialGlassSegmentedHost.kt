package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassSegmentedControl
import dev.supergooey.materialglass.components.GlassSegmentedControlDefaults
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassSegmentedControl] inside [InlineGlass] to
 * `MoltenTabBar` when MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSegmentedHost {

    const val TAG = "MG_COMPOSE_SEGMENTED"

    private class StateHolder {
        val labels: MutableState<List<String>> = mutableStateOf(emptyList())
        val selectedIndex: MutableIntState = mutableIntStateOf(0)
        var onSelect: ((Int) -> Unit)? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface SelectListener {
        fun onSelect(index: Int)
    }

    @JvmStatic
    fun sync(
        host: FrameLayout,
        titles: List<CharSequence>?,
        selectedIndex: Int,
        equalWidth: Boolean,
        listener: SelectListener?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val list = titles?.map { it.toString() }.orEmpty()
        val existing = findHost(host)
        if (!composeEnabled || !equalWidth || list.size !in 2..5) {
            existing?.visibility = View.GONE
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        state.labels.value = list
        state.selectedIndex.intValue = selectedIndex.coerceIn(0, list.size - 1)
        state.onSelect = if (listener != null) {
            { idx -> listener.onSelect(idx) }
        } else {
            null
        }
        wrapper.visibility = View.VISIBLE
        return true
    }

    @JvmStatic
    fun syncSelected(host: FrameLayout, selectedIndex: Int) {
        val wrapper = findHost(host) ?: return
        val state = states[wrapper] ?: return
        val size = state.labels.value.size
        if (size > 0 && selectedIndex in 0 until size) {
            state.selectedIndex.intValue = selectedIndex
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

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(parent: FrameLayout): View {
        val state = StateHolder()
        val wrapper = TouchLockFrameLayout(parent.context).apply {
            tag = TAG
            states[this] = state
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSegmentedControlDefaults.Height, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val labels = state.labels.value
                    if (labels.size >= 2) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            InlineGlass {
                                GlassSegmentedControl(
                                    selectedIndex = state.selectedIndex.intValue.coerceIn(0, labels.lastIndex),
                                    onSelect = { idx ->
                                        state.selectedIndex.intValue = idx
                                        state.onSelect?.invoke(idx)
                                    },
                                    count = labels.size,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { idx ->
                                    Text(
                                        text = labels[idx],
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}
